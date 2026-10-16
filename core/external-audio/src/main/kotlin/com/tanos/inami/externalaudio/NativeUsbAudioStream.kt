package com.tanos.inami.externalaudio

import com.tanos.inami.externalaudio.UsbAudioNativeBridge as Native
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

private const val DIAGNOSTICS_WRITE_INTERVAL = 64

internal class NativeUsbAudioStream(
    private val handle: Long,
    val request: UsbDirectStreamRequest,
    val ringBufferFrames: Int,
    private val onState: (ExternalAudioConnectionState, UsbDirectStreamStats?) -> Unit,
    private val onRelease: (NativeUsbAudioStream) -> Unit,
    /** Offered the engine on release; true when it was kept running for the next stream, which then owns it. */
    private val onPark: (NativeUsbAudioStream, Long) -> Boolean = { _, _ -> false },
) : ExternalAudioStream {
    private val released = AtomicBoolean(false)
    private var writesSinceDiagnostics = 0

    override val sampleRateHz: Int = request.plan.sourceRateHz
    override val outputSampleRateHz: Int = request.plan.outputRateHz
    override val channelCount: Int = request.pcm.channelCount
    override val bytesPerFrame: Int = request.pcm.bytesPerFrame
    override val bufferSizeInFrames: Long =
        ringBufferFrames.toLong() * request.plan.sourceRateHz / request.plan.outputRateHz

    override fun play() {
        withHandle(Native::nativePlay)
        onState(ExternalAudioConnectionState.STREAMING, stats())
    }

    override fun pause() {
        withHandle(Native::nativePause)
        onState(ExternalAudioConnectionState.PAUSED, stats())
    }

    override fun write(buffer: ByteBuffer): Int {
        if (released.get()) throw ExternalAudioStreamException(ExternalAudioError.DeviceDetached)
        if (!buffer.hasRemaining()) return 0
        val consumed = Native.write(handle, buffer)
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

    override fun flush() = withHandle(Native::nativeFlush)

    override fun drain() = withHandle(Native::nativeDrain)

    override fun setVolume(volume: Float) {
        if (!released.get()) Native.nativeSetVolume(handle, volume)
    }

    override fun release() {
        if (released.get()) return
        val finalStats = stats()
        if (!released.compareAndSet(false, true)) return
        if (onPark(this, handle)) {
            onState(ExternalAudioConnectionState.PAUSED, finalStats)
            return
        }
        Native.nativeRelease(handle)
        onState(ExternalAudioConnectionState.READY, finalStats)
        onRelease(this)
    }

    override fun positionUs(): Long {
        if (released.get()) return 0
        val frames = Native.nativePositionFrames(handle).coerceAtLeast(0)
        return frames * 1_000_000L / outputSampleRateHz
    }

    override fun isStalled(): Boolean = !released.get() && Native.nativeIsStalled(handle)

    override fun isDrained(): Boolean = released.get() || Native.nativeIsDrained(handle)

    override fun stats(): UsbDirectStreamStats {
        if (released.get()) return UsbDirectStreamStats()
        val values = Native.nativeStats(handle)
        fun value(index: Int): Long = values.getOrElse(index) { 0 }
        return UsbDirectStreamStats(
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
    }

    private inline fun withHandle(action: (Long) -> Unit) {
        if (!released.get()) action(handle)
    }

    private companion object {
        const val ENODEV = -19
    }
}
