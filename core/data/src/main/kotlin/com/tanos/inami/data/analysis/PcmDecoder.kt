package com.tanos.inami.data.analysis

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

class DecodeException(uri: Uri, cause: Throwable? = null) :
    Exception("Failed to decode audio from $uri", cause)

/**
 * Streaming offline PCM decoder (MediaExtractor + synchronous MediaCodec). Chunks are handed
 * to [onSamples] as they decode — nothing buffers the whole track, so 10-minute files stay
 * cheap. Handles content://, file:// and SAF uris uniformly via setDataSource(context, uri).
 */
@Singleton
class PcmDecoder @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    data class PcmFormat(val sampleRate: Int, val channels: Int, val durationUs: Long)

    suspend fun decode(
        uri: Uri,
        startUs: Long = 0L,
        endUs: Long = Long.MAX_VALUE,
        onFormat: (PcmFormat) -> Unit = {},
        onSamples: (samples: ShortArray, count: Int) -> Unit,
    ): Unit = withContext(ioDispatcher) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: throw DecodeException(uri)
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: throw DecodeException(uri)
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            onFormat(PcmFormat(sampleRate, channels, durationUs))
            if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var reusable = ShortArray(8_192)
            var inputDone = false
            var outputDone = false
            while (!outputDone && currentCoroutineContext().isActive) {
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex) ?: continue
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0 || extractor.sampleTime > endUs) {
                            decoder.queueInputBuffer(
                                inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
                if (outputIndex >= 0) {
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    val outputBuffer = decoder.getOutputBuffer(outputIndex)
                    if (outputBuffer != null && bufferInfo.size > 0) {
                        val shortBuffer = outputBuffer
                            .position(bufferInfo.offset)
                            .let { outputBuffer.asShortBuffer() }
                        val count = bufferInfo.size / 2
                        if (reusable.size < count) reusable = ShortArray(count)
                        shortBuffer.get(reusable, 0, count)
                        onSamples(reusable, count)
                    }
                    decoder.releaseOutputBuffer(outputIndex, false)
                    if (bufferInfo.presentationTimeUs > endUs) outputDone = true
                }
            }
        } catch (error: DecodeException) {
            throw error
        } catch (error: Exception) {
            throw DecodeException(uri, error)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    data class Range(val startUs: Long, val endUs: Long)

    /**
     * Decodes several windows of one file through a single extractor and codec. A song needs nineteen short windows for
     * its tempo, brightness and density; opening a codec for each one cost more than the decoding itself, so the ranges
     * are seeked through one session in ascending order instead. Sorted seeks avoid a full-file jump back when a density
     * window starts before the last tempo window. A range that decodes nothing is a failure: the caller re-reads it the
     * slow way rather than writing a measurement it cannot trust.
     */
    suspend fun decodeRanges(
        uri: Uri,
        ranges: List<Range>,
        onFormat: (PcmFormat) -> Unit = {},
        onSamples: (rangeIndex: Int, samples: ShortArray, count: Int) -> Unit,
    ): Unit = withContext(ioDispatcher) {
        if (ranges.isEmpty()) return@withContext
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: throw DecodeException(uri)
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: throw DecodeException(uri)
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            onFormat(PcmFormat(sampleRate, channels, durationUs))

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var reusable = ShortArray(16_384)
            ranges.withIndex().sortedBy { it.value.startUs }.forEach { (rangeIndex, range) ->
                if (!currentCoroutineContext().isActive) return@withContext
                decoder.flush()
                extractor.seekTo(range.startUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                var inputDone = false
                var rangeDone = false
                while (!rangeDone && currentCoroutineContext().isActive) {
                    if (!inputDone) {
                        val inputIndex = decoder.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                        if (inputIndex >= 0) {
                            val inputBuffer = decoder.getInputBuffer(inputIndex) ?: continue
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0 || extractor.sampleTime > range.endUs) {
                                decoder.queueInputBuffer(
                                    inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
                    if (outputIndex >= 0) {
                        val time = bufferInfo.presentationTimeUs
                        val outputBuffer = decoder.getOutputBuffer(outputIndex)
                        // Seeks land on the previous key frame, so anything before the window is pre-roll: drop it.
                        if (outputBuffer != null && bufferInfo.size > 0 && time >= range.startUs && time <= range.endUs) {
                            val shortBuffer = outputBuffer
                                .position(bufferInfo.offset)
                                .let { outputBuffer.asShortBuffer() }
                            val count = bufferInfo.size / 2
                            if (reusable.size < count) reusable = ShortArray(count)
                            shortBuffer.get(reusable, 0, count)
                            onSamples(rangeIndex, reusable, count)
                        }
                        decoder.releaseOutputBuffer(outputIndex, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || time > range.endUs) rangeDone = true
                    }
                }
            }
        } catch (error: DecodeException) {
            throw error
        } catch (error: Exception) {
            throw DecodeException(uri, error)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private companion object {
        const val DEQUEUE_TIMEOUT_US = 10_000L
    }
}
