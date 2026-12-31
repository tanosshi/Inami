package com.tanos.inami.playback.external

import android.media.AudioDeviceInfo
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import com.tanos.inami.externalaudio.ExternalAudioError
import com.tanos.inami.externalaudio.ExternalAudioStream
import com.tanos.inami.externalaudio.ExternalAudioStreamException
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@UnstableApi
internal class UsbDirectAudioOutput(
    private val stream: ExternalAudioStream,
    private val bitPerfectActive: Boolean,
    private val softwareVolume: Boolean,
    systemGain: StateFlow<Float>?,
    scope: CoroutineScope,
    private val onEngineFailure: (String) -> Boolean = { false },
) : AudioOutput {
    private val listeners = CopyOnWriteArraySet<AudioOutput.Listener>()
    private var playing = false
    @Volatile private var released = false
    private var positionAdvancingReported = false
    private var lastUnderrunCount = 0L
    private var lastPacketErrors = 0L
    private var errorWindowBase = 0L
    private var errorWindowStartMs = 0L
    @Volatile private var abandoned = false
    @Volatile private var lostAtMs = NOT_LOST
    @Volatile private var writtenFrames = 0L
    @Volatile private var lastPositionUs = 0L
    @Volatile private var playerVolume = 1f
    @Volatile private var mediaVolume = systemGain?.value ?: 1f
    private val gainJob = systemGain?.takeIf { softwareVolume }?.let { gain ->
        scope.launch {
            gain.collect {
                mediaVolume = it
                applyVolume()
            }
        }
    }

    /** Nothing written from here on can be heard, so the sink has to be able to leave this output. */
    private val isDead: Boolean
        get() = abandoned || (lostAtMs != NOT_LOST && SystemClock.elapsedRealtime() - lostAtMs > LOSS_GRACE_MS)

    init {
        applyVolume()
    }

    override fun play() {
        if (released) return
        playing = true
        try {
            if (stream.isReleased) loseAtOnce() else stream.play()
        } catch (_: ExternalAudioStreamException) {
            // Released while paused and not there any more.
            loseAtOnce()
        }
    }

    /** Someone pressed play knowing the DAC is gone, so there is nothing to wait for. */
    private fun loseAtOnce() {
        lostAtMs = SystemClock.elapsedRealtime() - LOSS_GRACE_MS - 1
    }

    /**
     * An unplugged DAC is not an engine fault. The audio is held for a moment, so Android can pause first if it wants
     * to; only then does playback move on to wherever it should go next.
     */
    private fun noticeLoss(): Boolean {
        if (lostAtMs == NOT_LOST && stream.isReleased) lostAtMs = SystemClock.elapsedRealtime()
        return lostAtMs != NOT_LOST
    }

    override fun pause() {
        if (released) return
        playing = false
        stream.pause()
    }

    override fun write(
        buffer: ByteBuffer,
        encodedAccessUnitCount: Int,
        presentationTimeUs: Long,
    ): Boolean {
        if (released) throw AudioOutput.WriteException(ERROR_RELEASED, false)
        if (isDead) return drop(buffer)
        if (noticeLoss()) return false
        val offered = buffer.remaining()
        try {
            stream.write(buffer)
        } catch (error: Exception) {
            if ((error as? ExternalAudioStreamException)?.error == ExternalAudioError.DeviceDetached) {
                lostAtMs = SystemClock.elapsedRealtime()
                return false
            }
            abandoned = onEngineFailure("the engine stopped (${error.message})")
            if (!abandoned) throw AudioOutput.WriteException(ERROR_NATIVE_WRITE, true)
            return drop(buffer)
        }
        writtenFrames += (offered - buffer.remaining()) / stream.bytesPerFrame
        reportRuntimeEvents()
        return !buffer.hasRemaining()
    }

    private fun drop(buffer: ByteBuffer): Boolean {
        writtenFrames += buffer.remaining() / stream.bytesPerFrame
        buffer.position(buffer.limit())
        return true
    }

    override fun flush() {
        positionAdvancingReported = false
        lastUnderrunCount = 0
        writtenFrames = 0
        lastPositionUs = 0
        if (!released) stream.flush()
    }

    // Media3 calls stop() after the last buffer: everything already written must still play out.
    override fun stop() {
        if (!released) stream.drain()
    }

    override fun release() {
        if (released) return
        released = true
        playing = false
        gainJob?.cancel()
        stream.release()
        listeners.forEach(AudioOutput.Listener::onReleased)
        listeners.clear()
    }

    override fun setVolume(volume: Float) {
        playerVolume = volume
        applyVolume()
    }

    private fun applyVolume() {
        if (!released && softwareVolume && !bitPerfectActive) {
            stream.setVolume((playerVolume * mediaVolume).coerceIn(0f, 1f))
        }
    }

    override fun isOffloadedPlayback(): Boolean = false

    override fun getAudioSessionId(): Int = C.AUDIO_SESSION_ID_UNSET

    /** The rate of what is written here; the sink counts in it, whatever rate the DAC runs at. */
    override fun getSampleRate(): Int = stream.sampleRateHz

    override fun getBufferSizeInFrames(): Long = stream.bufferSizeInFrames

    /**
     * The sink only leaves an output once everything it wrote has played. A dead one never gets there, so it counts
     * the rest as played.
     */
    override fun getPositionUs(): Long {
        val lost = noticeLoss()
        return when {
            isDead -> maxOf(lastPositionUs, writtenFrames * C.MICROS_PER_SECOND / stream.sampleRateHz)
            lost -> lastPositionUs
            else -> stream.positionUs().also { lastPositionUs = it }
        }
    }

    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT

    override fun isStalled(): Boolean {
        if (noticeLoss() || abandoned) return isDead
        if (!stream.isStalled()) return false
        abandoned = onEngineFailure("the DAC stopped accepting audio")
        return true
    }

    override fun addListener(listener: AudioOutput.Listener) {
        listeners += listener
    }

    override fun removeListener(listener: AudioOutput.Listener) {
        listeners -= listener
    }

    override fun setPlaybackParameters(playbackParams: PlaybackParameters) = Unit

    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) = Unit

    override fun setOffloadEndOfStream() = Unit

    override fun attachAuxEffect(effectId: Int) = Unit

    override fun setAuxEffectSendLevel(level: Float) = Unit

    override fun setPreferredDevice(preferredDevice: AudioDeviceInfo?) = Unit

    private fun reportRuntimeEvents() {
        if (playing && !positionAdvancingReported) {
            positionAdvancingReported = true
            listeners.forEach { it.onPositionAdvancing(System.currentTimeMillis()) }
        }
        val stats = stream.stats()
        val underruns = stats.underrunCount
        val grew = underruns > lastUnderrunCount
        // A flush starts the count again.
        lastUnderrunCount = underruns
        if (grew) {
            listeners.forEach(AudioOutput.Listener::onUnderrun)
        }
        // Counted over a short window: a lost packet now and then over a long session is not a broken DAC.
        val now = SystemClock.elapsedRealtime()
        if (now - errorWindowStartMs >= ERROR_WINDOW_MS || stats.packetErrorCount < errorWindowBase) {
            errorWindowStartMs = now
            errorWindowBase = lastPacketErrors.coerceAtMost(stats.packetErrorCount)
        }
        lastPacketErrors = stats.packetErrorCount
        val recentErrors = stats.packetErrorCount - errorWindowBase
        if (!abandoned && recentErrors >= MAX_PACKET_ERRORS) {
            abandoned = onEngineFailure("$recentErrors USB transfers failed (error ${stats.lastNativeError})")
        }
    }

    private companion object {
        const val ERROR_RELEASED = -20_001
        const val ERROR_NATIVE_WRITE = -20_002
        const val MAX_PACKET_ERRORS = 64L
        const val ERROR_WINDOW_MS = 5_000L
        const val LOSS_GRACE_MS = 1_500L
        const val NOT_LOST = Long.MIN_VALUE
    }
}
