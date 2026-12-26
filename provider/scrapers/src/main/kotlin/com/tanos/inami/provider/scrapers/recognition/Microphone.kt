package com.tanos.inami.provider.scrapers.recognition

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.tanos.inami.data.recognition.RecognitionProblem
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** 16-bit mono sound at [AudioFingerprint.SAMPLE_RATE], for as long as it is collected. */
internal fun interface SoundSource {
    fun sound(): Flow<ShortArray>
}

internal class SoundUnavailableException(val problem: RecognitionProblem, cause: Throwable? = null) :
    IOException("microphone unavailable", cause)

internal class Microphone : SoundSource {
    override fun sound(): Flow<ShortArray> = flow {
        val recorder = open()
        try {
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) unavailable()
            val buffer = ShortArray(CHUNK)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) unavailable()
                emit(buffer.copyOf(read))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IllegalStateException) {
            unavailable(error)
        } finally {
            recorder.release()
        }
    }.flowOn(Dispatchers.IO)

    /** The voice recognition input comes without the noise suppression and automatic gain that eat music. */
    private fun open(): AudioRecord =
        open(MediaRecorder.AudioSource.VOICE_RECOGNITION) ?: open(MediaRecorder.AudioSource.MIC) ?: unavailable()

    @SuppressLint("MissingPermission")
    private fun open(source: Int): AudioRecord? {
        val format = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioRecord.getMinBufferSize(AudioFingerprint.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, format)
        if (minimum <= 0) return null
        val recorder = try {
            AudioRecord(source, AudioFingerprint.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, format, maxOf(minimum, BUFFER_BYTES))
        } catch (_: IllegalArgumentException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
        if (recorder.state == AudioRecord.STATE_INITIALIZED) return recorder
        recorder.release()
        return null
    }

    private fun unavailable(cause: Throwable? = null): Nothing =
        throw SoundUnavailableException(RecognitionProblem.MICROPHONE_UNAVAILABLE, cause)

    private companion object {
        /** A tenth of a second, so the level on screen follows the music. */
        const val CHUNK = AudioFingerprint.SAMPLE_RATE / 10

        /** One second, so a busy phone doesn't drop sound. */
        const val BUFFER_BYTES = AudioFingerprint.SAMPLE_RATE * 2
    }
}
