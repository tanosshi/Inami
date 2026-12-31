package com.tanos.inami.externalaudio

import com.tanos.inami.externalaudio.UsbAudioNativeBridge as Native
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DIAGNOSTICS_WRITE_INTERVAL = 64
private const val IDLE_RELEASE_MS = 20_000L

internal class NativeUsbAudioStream(
    initialHandle: Long,
    val request: UsbDirectStreamRequest,
    val ringBufferFrames: Int,
    private val onState: (ExternalAudioConnectionState, UsbDirectStreamStats?) -> Unit,
    private val onRelease: (NativeUsbAudioStream) -> Unit,
    /** Offered the engine on release; true when it was kept running for the next stream, which then owns it. */
    private val onPark: (NativeUsbAudioStream, Long) -> Boolean = { _, _ -> false },
    /** Called after a long pause released the engine, so the manager can hand the DAC back to Android. */
    private val onIdleReleased: (NativeUsbAudioStream) -> Unit = {},
    /** Opens a fresh engine for [request]; 0 when the DAC is gone or refuses. */
    private val onReopen: (NativeUsbAudioStream) -> Long = { 0L },
) : ExternalAudioStream {
    private val released = AtomicBoolean(false)
    private val idleScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val handleLock = Any()
    /** Held while talking to the DAC's clock, which can take a second, so the engine is not freed meanwhile. */
    private val clockLock = Any()
    private var idleJob: Job? = null
    private var writesSinceDiagnostics = 0
    private var lastStats = UsbDirectStreamStats()
    private var lastClockRepairs = 0L
    /** The wrong rate this DAC reports even right after its clock was set; 0 when it reports correctly. */
    @Volatile private var misreportedRateHz = settledReadback(initialHandle)

    @Volatile private var handle: Long = initialHandle
    @Volatile private var idleReleased = false
    @Volatile private var playing = false
    @Volatile private var volume = 1f
    /** Playhead carried across an idle release, so resuming does not look like a seek back to zero. */
    @Volatile private var positionBaseUs = 0L

    override val sampleRateHz: Int = request.plan.sourceRateHz
    override val outputSampleRateHz: Int = request.plan.outputRateHz
    override val channelCount: Int = request.pcm.channelCount
    override val bytesPerFrame: Int = request.pcm.bytesPerFrame
    override val bufferSizeInFrames: Long =
        ringBufferFrames.toLong() * request.plan.sourceRateHz / request.plan.outputRateHz

    override val isReleased: Boolean get() = released.get()

    override fun play() {
        if (released.get()) return
        playing = true
        cancelIdleRelease()
        if (liveHandle() == 0L) reopen()
        withHandle(Native::nativePlay)
        onState(ExternalAudioConnectionState.STREAMING, stats())
    }

    override fun pause() {
        playing = false
        withHandle(Native::nativePause)
        if (request.keepAliveWhilePaused) cancelIdleRelease() else scheduleIdleRelease()
        onState(ExternalAudioConnectionState.PAUSED, stats())
    }

    override fun write(buffer: ByteBuffer): Int {
        if (released.get()) throw ExternalAudioStreamException(ExternalAudioError.DeviceDetached)
        if (!buffer.hasRemaining()) return 0
        // A write means playback is being prepared again; take the DAC back before dropping audio on the floor.
        if (idleReleased) reopen()
        val consumed = synchronized(handleLock) {
            val live = handle
            if (live == 0L) throw ExternalAudioStreamException(ExternalAudioError.DeviceDetached)
            Native.write(live, buffer)
        }
        if (consumed < 0) {
            val error = if (consumed == -ENODEV) {
                ExternalAudioError.DeviceDetached
            } else {
                ExternalAudioError.NativeFailure("write", consumed)
            }
            onState(ExternalAudioConnectionState.ERROR, stats().copy(lastNativeError = consumed))
            throw ExternalAudioStreamException(error)
        }
        buffer.position(buffer.position() + consumed)
        if (consumed > 0 && ++writesSinceDiagnostics >= DIAGNOSTICS_WRITE_INTERVAL) {
            writesSinceDiagnostics = 0
            onState(ExternalAudioConnectionState.STREAMING, stats())
        }
        return consumed
    }

    override fun flush() {
        cancelIdleRelease()
        positionBaseUs = 0L
        withHandle(Native::nativeFlush)
    }

    override fun drain() = withHandle(Native::nativeDrain)

    override fun setVolume(volume: Float) {
        this.volume = volume
        if (released.get() || idleReleased) return
        withHandle { Native.nativeSetVolume(it, volume) }
    }

    override fun release() {
        if (released.get()) return
        playing = false
        cancelIdleRelease()
        val finalStats = stats()
        if (!released.compareAndSet(false, true)) return
        val live = synchronized(handleLock) {
            val current = handle
            handle = 0L
            current
        }
        val isParked = synchronized(clockLock) {
            live != 0L && onPark(this, live).also { kept -> if (!kept) Native.nativeRelease(live) }
        }
        if (isParked) {
            onState(ExternalAudioConnectionState.PAUSED, finalStats)
            idleScope.cancel()
            return
        }
        onState(ExternalAudioConnectionState.READY, finalStats)
        onRelease(this)
        idleScope.cancel()
    }

    override fun positionUs(): Long {
        if (released.get()) return 0L
        val frames = synchronized(handleLock) {
            val live = handle
            if (live == 0L) return positionBaseUs
            Native.nativePositionFrames(live).coerceAtLeast(0L)
        }
        return positionBaseUs + frames * 1_000_000L / outputSampleRateHz
    }

    override fun isStalled(): Boolean {
        if (released.get() || idleReleased) return false
        return withHandleResult(Native::nativeIsStalled, false)
    }

    override fun isDrained(): Boolean {
        if (released.get() || idleReleased) return true
        return withHandleResult(Native::nativeIsDrained, true)
    }

    override fun stats(): UsbDirectStreamStats {
        if (released.get()) return UsbDirectStreamStats()
        val values = synchronized(handleLock) {
            val live = handle
            if (live == 0L) return lastStats
            Native.nativeStats(live)
        }
        fun value(index: Int): Long = values.getOrElse(index) { 0 }
        val stats = UsbDirectStreamStats(
            writtenFrames = value(Native.STAT_WRITTEN),
            playedFrames = value(Native.STAT_PLAYED),
            bufferedFrames = value(Native.STAT_BUFFERED),
            underrunCount = value(Native.STAT_UNDERRUNS),
            packetErrorCount = value(Native.STAT_PACKET_ERRORS),
            shortTransferCount = value(Native.STAT_SHORT_TRANSFERS),
            lastNativeError = value(Native.STAT_LAST_ERROR).toInt(),
            feedbackErrorCount = value(Native.STAT_FEEDBACK_ERRORS),
            measuredRateMilliHz = value(Native.STAT_MEASURED_RATE),
            driftPpm = value(Native.STAT_DRIFT),
            inexactSampleCount = value(Native.STAT_INEXACT),
            resampling = value(Native.STAT_RESAMPLING) == 1L,
            kernelDriverDetached = value(Native.STAT_DETACHED) == 1L,
            feedbackMode = when (value(Native.STAT_FEEDBACK_MODE)) {
                1L -> UsbFeedbackMode.EXPLICIT
                2L -> UsbFeedbackMode.IMPLICIT
                else -> UsbFeedbackMode.NONE
            },
            highSpeed = value(Native.STAT_HIGH_SPEED) == 1L,
            clockReadbackRateHz = value(Native.STAT_CLOCK_READBACK).toInt(),
        )
        lastStats = stats
        lastClockRepairs = value(Native.STAT_CLOCK_REPAIRS)
        return stats
    }

    val clockRepairCount: Long
        get() {
            stats()
            return lastClockRepairs
        }

    /**
     * Reads the DAC's clock after a suspend and puts it back on the stream's rate. A stale clock plays the file at
     * the wrong speed, so the caller must not report bit-perfect delivery while the readback disagrees.
     */
    fun verifyClock(): DacClockReport = synchronized(clockLock) { verifyClockLocked() }

    private fun verifyClockLocked(): DacClockReport {
        val expected = outputSampleRateHz
        val live = synchronized(handleLock) { if (released.get() || idleReleased) 0L else handle }
        if (live == 0L) return DacClockReport(expected, 0, repaired = false)
        val readback = Native.nativeClockReadback(live)
        if (readback == expected) misreportedRateHz = 0
        // Programming the clock interrupts the sound. A DAC that never reports its rate correctly keeps playing.
        if (readback <= 0 || readback == expected || readback == misreportedRateHz) {
            return DacClockReport(expected, readback.coerceAtLeast(0), repaired = false)
        }
        val repairedRate = Native.nativeRepairClock(live)
        if (repairedRate == 0) return DacClockReport(expected, 0, repaired = true, error = -1)
        if (repairedRate > 0 && repairedRate != expected) misreportedRateHz = repairedRate
        val after = if (repairedRate > 0) repairedRate else Native.nativeClockReadback(live)
        return DacClockReport(
            expectedHz = expected,
            readbackHz = after.coerceAtLeast(0),
            repaired = true,
            error = if (repairedRate < 0) repairedRate else 0,
        )
    }

    private fun reopen() {
        val fresh = onReopen(this)
        if (fresh == 0L) throw ExternalAudioStreamException(ExternalAudioError.DeviceDetached)
        synchronized(handleLock) {
            handle = fresh
            idleReleased = false
        }
        // A fresh engine starts at unity; the slider position the listener set must survive the reopen.
        Native.nativeSetVolume(fresh, volume)
        lastStats = UsbDirectStreamStats()
        lastClockRepairs = 0L
        misreportedRateHz = settledReadback(fresh)
    }

    private fun settledReadback(handle: Long): Int {
        val readback = Native.nativeStats(handle).getOrElse(Native.STAT_CLOCK_READBACK) { 0L }.toInt()
        return if (readback == request.plan.outputRateHz) 0 else readback
    }

    private fun scheduleIdleRelease() {
        cancelIdleRelease()
        idleJob = idleScope.launch {
            delay(IDLE_RELEASE_MS)
            releaseWhileIdle()
        }
    }

    private fun cancelIdleRelease() {
        idleJob?.cancel()
        idleJob = null
    }

    private fun releaseWhileIdle() {
        if (released.get() || playing) return
        val finalStats = stats()
        val position = positionUs()
        val live = synchronized(handleLock) {
            val current = handle
            if (current == 0L) return
            handle = 0L
            idleReleased = true
            current
        }
        positionBaseUs = position
        synchronized(clockLock) { Native.nativeRelease(live) }
        onIdleReleased(this)
        onState(ExternalAudioConnectionState.PAUSED, finalStats)
    }

    private fun liveHandle(): Long = synchronized(handleLock) { if (idleReleased) 0L else handle }

    private inline fun withHandle(action: (Long) -> Unit) {
        synchronized(handleLock) {
            val live = handle
            if (live != 0L && !released.get()) action(live)
        }
    }

    private inline fun <T> withHandleResult(action: (Long) -> T, fallback: T): T =
        synchronized(handleLock) {
            val live = handle
            if (live == 0L || released.get()) fallback else action(live)
        }

    private companion object {
        const val ENODEV = -19
    }
}
