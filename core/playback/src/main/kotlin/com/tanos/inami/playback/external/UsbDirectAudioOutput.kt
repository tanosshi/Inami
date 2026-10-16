package com.tanos.inami.playback.external

import android.media.AudioDeviceInfo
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
    private val decision: ExternalAudioRouteDecision.Direct,
    systemGain: StateFlow<Float>?,
    scope: CoroutineScope,
    private val onEngineFailure: (String) -> Boolean = { false },
) : AudioOutput {
    private val listeners = CopyOnWriteArraySet<AudioOutput.Listener>()
    private var playing = false
    @Volatile private var released = false
    private var positionAdvancingReported = false
    private var lastUnderrunCount = 0L
    @Volatile private var abandoned = false
    @Volatile private var detachedAtMs = 0L
    @Volatile private var playerVolume = 1f
    @Volatile private var mediaVolume = systemGain?.value ?: 1f
    private val gainJob = systemGain?.takeIf { decision.softwareVolume }?.let { gain ->
        scope.launch {
            gain.collect {
                mediaVolume = it
                applyVolume()
            }
        }
    }

    init {
        applyVolume()
    }

    override fun play() {
        if (released) return
        playing = true
        stream.play()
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
        if (abandoned) {
            buffer.position(buffer.limit())
            return true
        }
        if (detachedAtMs != 0L) return false
        try {
            stream.write(buffer)
        } catch (error: Exception) {
            if ((error as? ExternalAudioStreamException)?.error == ExternalAudioError.DeviceDetached) {
                // An unplugged DAC is not an engine fault. Hold the audio briefly so "Pause when disconnected"
                // pauses first; only then is the output rebuilt for wherever playback should go next.
                detachedAtMs = System.currentTimeMillis()
                return false
            }
            abandoned = onEngineFailure("the engine stopped (${error.message})")
            if (!abandoned) throw AudioOutput.WriteException(ERROR_NATIVE_WRITE, true)
            buffer.position(buffer.limit())
            return true
        }
        reportRuntimeEvents()
        return !buffer.hasRemaining()
    }

    override fun flush() {
        positionAdvancingReported = false
        lastUnderrunCount = 0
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
        if (!released && decision.softwareVolume && !decision.bitPerfectActive) {
            stream.setVolume((playerVolume * mediaVolume).coerceIn(0f, 1f))
        }
    }

    override fun isOffloadedPlayback(): Boolean = false

    override fun getAudioSessionId(): Int = C.AUDIO_SESSION_ID_UNSET

    override fun getSampleRate(): Int = stream.outputSampleRateHz

    override fun getBufferSizeInFrames(): Long = stream.bufferSizeInFrames

    override fun getPositionUs(): Long = stream.positionUs()

    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT

    override fun isStalled(): Boolean {
        if (abandoned) return true
        if (detachedAtMs != 0L) return System.currentTimeMillis() - detachedAtMs > DETACH_GRACE_MS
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
        if (underruns > lastUnderrunCount) {
            lastUnderrunCount = underruns
            listeners.forEach(AudioOutput.Listener::onUnderrun)
        }
        if (!abandoned && stats.packetErrorCount >= MAX_PACKET_ERRORS) {
            abandoned = onEngineFailure("${stats.packetErrorCount} USB transfers failed (error ${stats.lastNativeError})")
        }
    }

    private companion object {
        const val ERROR_RELEASED = -20_001
        const val ERROR_NATIVE_WRITE = -20_002
        const val MAX_PACKET_ERRORS = 64L
        const val DETACH_GRACE_MS = 1_500L
    }
}
