package com.tanos.inami.data.analysis

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.media3.decoder.ffmpeg.InProcessAudioDecoder
import com.tanos.inami.externalaudio.XiphPacketDecoder
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

class DecodeException(uri: Uri, cause: Throwable? = null) :
    Exception("Failed to decode audio from $uri", cause)

/**
 * Streaming offline PCM decoder. Chunks are handed to [onSamples] as they decode — nothing buffers the whole track, so
 * 10-minute files stay cheap. Handles content://, file:// and SAF uris through one file descriptor; DSF and DSDIFF,
 * which MediaExtractor cannot open, go through [DsdPcmReader].
 *
 * Decoding stays in this process wherever it can: PCM the extractor already produced (Android's FLAC and WAV
 * extractors) is read as is, and compressed tracks go through FFmpeg. MediaCodec is the fallback for anything FFmpeg
 * lacks; its software decoders run in another process, and the per-frame binder calls made an MP3 index several
 * times slower than the decoding itself.
 */
@Singleton
class PcmDecoder @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    data class PcmFormat(val sampleRate: Int, val channels: Int, val durationUs: Long)

    data class Range(val startUs: Long, val endUs: Long)

    private class SampleSink(
        private val durationUs: Long,
        private val onFormat: (PcmFormat) -> Unit,
        private val onRangeStart: (rangeIndex: Int, timeUs: Long) -> Unit,
        private val onSamples: (rangeIndex: Int, samples: ShortArray, count: Int) -> Unit,
    ) {
        private var channels = 0
        private var startedRange = -1

        fun accept(rangeIndex: Int, samples: ShortArray, count: Int, sampleRate: Int, channelCount: Int, timeUs: Long) {
            if (count <= 0 || sampleRate <= 0 || channelCount <= 0) return
            if (channels == 0) {
                channels = channelCount
                onFormat(PcmFormat(sampleRate, channelCount, durationUs))
            }
            if (rangeIndex != startedRange) {
                startedRange = rangeIndex
                onRangeStart(rangeIndex, timeUs)
            }
            if (channelCount == channels) onSamples(rangeIndex, samples, count)
        }
    }

    private class SampleSinkFactory(
        private val onFormat: (PcmFormat) -> Unit,
        private val onRangeStart: (rangeIndex: Int, timeUs: Long) -> Unit,
        private val onSamples: (rangeIndex: Int, samples: ShortArray, count: Int) -> Unit,
    ) {
        fun create(durationUs: Long) = SampleSink(durationUs, onFormat, onRangeStart, onSamples)
    }

    suspend fun decode(
        uri: Uri,
        startUs: Long = 0L,
        endUs: Long = Long.MAX_VALUE,
        onFormat: (PcmFormat) -> Unit = {},
        onSamples: (samples: ShortArray, count: Int) -> Unit,
    ): Unit = decodeRanges(uri, listOf(Range(startUs.coerceAtLeast(0L), endUs)), onFormat = onFormat) { _, samples, count ->
        onSamples(samples, count)
    }

    suspend fun durationUs(uri: Uri): Long = withContext(ioDispatcher) {
        val descriptor = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (error: Exception) {
            throw DecodeException(uri, error)
        } ?: throw DecodeException(uri)
        descriptor.use { file ->
            if (isDsd(file)) return@withContext DsdPcmReader.open(FileInputStream(file.fileDescriptor).channel).durationUs
            val (demuxer, track) = openDemuxer(uri, file, AudioDemuxer.Kind.PLATFORM)
            try {
                demuxer.trackFormat(track).long(MediaFormat.KEY_DURATION).takeIf { it > 0L }?.let { return@withContext it }
                demuxer.selectTrack(track)
                var lastUs = 0L
                while (currentCoroutineContext().isActive) {
                    val timeUs = demuxer.sampleTime
                    if (timeUs < 0L) break
                    lastUs = maxOf(lastUs, timeUs)
                    if (!demuxer.advance()) break
                }
                lastUs
            } finally {
                runCatching { demuxer.release() }
            }
        }
    }

    private fun AudioDemuxer.audioTrack(): Int? = (0 until trackCount).firstOrNull { index ->
        trackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
    }

    /** The requested demuxer, or Media3's when the platform one cannot open the file or finds no audio in it. */
    private fun openDemuxer(uri: Uri, file: ParcelFileDescriptor, kind: AudioDemuxer.Kind): Pair<AudioDemuxer, Int> {
        var failure: Exception? = null
        val kinds = if (kind == AudioDemuxer.Kind.PLATFORM) AudioDemuxer.Kind.entries else listOf(kind)
        for (candidate in kinds) {
            val demuxer = try {
                AudioDemuxer.open(candidate, context, file.fileDescriptor)
            } catch (error: Exception) {
                failure = error
                continue
            }
            val track = runCatching { demuxer.audioTrack() }.getOrNull()
            if (track != null) return demuxer to track
            runCatching { demuxer.release() }
        }
        throw UnsupportedAudioException("No extractor reads audio from $uri", failure)
    }

    /**
     * Decodes several windows of one file through a single extractor and decoder, seeking through them in ascending
     * order so a density window that starts before the last tempo window never costs a jump back. [onFormat] runs once,
     * before the first samples, and never when nothing decodes. Throws [UnsupportedAudioException] for files no decoder
     * here can read, and [DecodeException] for everything else. Everything runs on [dispatcher], samples included.
     */
    suspend fun decodeRanges(
        uri: Uri,
        ranges: List<Range>,
        demuxer: AudioDemuxer.Kind = AudioDemuxer.Kind.PLATFORM,
        dispatcher: CoroutineDispatcher = ioDispatcher,
        onFormat: (PcmFormat) -> Unit = {},
        onRangeStart: (rangeIndex: Int, timeUs: Long) -> Unit = { _, _ -> },
        onSamples: (rangeIndex: Int, samples: ShortArray, count: Int) -> Unit,
    ): Unit = withContext(dispatcher) {
        if (ranges.isEmpty()) return@withContext
        val ordered = ranges.withIndex().sortedBy { it.value.startUs }
        val descriptor = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (error: Exception) {
            throw DecodeException(uri, error)
        } ?: throw DecodeException(uri)
        descriptor.use { file ->
            try {
                if (isDsd(file)) {
                    decodeDsd(file, ordered, SampleSinkFactory(onFormat, onRangeStart, onSamples))
                } else {
                    decodeExtracted(uri, file, demuxer, ordered, SampleSinkFactory(onFormat, onRangeStart, onSamples))
                }
            } catch (error: UnsupportedAudioException) {
                throw error
            } catch (error: DecodeException) {
                throw error
            } catch (error: Exception) {
                throw DecodeException(uri, error)
            }
        }
    }

    private fun isDsd(file: ParcelFileDescriptor): Boolean {
        val head = ByteBuffer.allocate(16)
        FileInputStream(file.fileDescriptor).channel.read(head, 0)
        return DsdPcmReader.isDsd(head.array(), head.position())
    }

    private suspend fun decodeDsd(
        file: ParcelFileDescriptor,
        ranges: List<IndexedValue<Range>>,
        sinks: SampleSinkFactory,
    ) {
        val reader = DsdPcmReader.open(FileInputStream(file.fileDescriptor).channel)
        val sink = sinks.create(reader.durationUs)
        val context = currentCoroutineContext()
        reader.read(ranges, isActive = { context.isActive }) { rangeIndex, samples, count ->
            sink.accept(rangeIndex, samples, count, reader.pcmRateHz, reader.channels, ranges.first { it.index == rangeIndex }.value.startUs)
        }
    }

    private suspend fun decodeExtracted(
        uri: Uri,
        file: ParcelFileDescriptor,
        kind: AudioDemuxer.Kind,
        ranges: List<IndexedValue<Range>>,
        sinks: SampleSinkFactory,
    ) {
        val (extractor, trackIndex) = openDemuxer(uri, file, kind)
        var inProcess: PacketDecoder? = null
        var codec: MediaCodec? = null
        try {
            extractor.selectTrack(trackIndex)
            val format = extractor.trackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: throw UnsupportedAudioException("No mime in $uri")
            val sink = sinks.create(format.long(MediaFormat.KEY_DURATION))
            val declaredRate = format.int(MediaFormat.KEY_SAMPLE_RATE)
            val declaredChannels = format.int(MediaFormat.KEY_CHANNEL_COUNT)
            if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
                readPcm(extractor, format, ranges) { rangeIndex, samples, count, timeUs ->
                    sink.accept(rangeIndex, samples, count, declaredRate, declaredChannels, timeUs)
                }
                return
            }
            inProcess = openPacketDecoder(mime, format)
            val packetDecoder = inProcess
            if (packetDecoder != null) {
                decodeInProcess(extractor, format, packetDecoder, ranges) { rangeIndex, samples, count, timeUs ->
                    sink.accept(rangeIndex, samples, count, packetDecoder.sampleRate(declaredRate), packetDecoder.channels, timeUs)
                }
            } else {
                val decoder = try {
                    MediaCodec.createDecoderByType(mime).also { codec = it }
                } catch (error: Exception) {
                    throw UnsupportedAudioException("No decoder for $mime", error)
                }
                decoder.configure(format, null, null, 0)
                decoder.start()
                decodeWithCodec(extractor, decoder, ranges, sink)
            }
        } finally {
            runCatching { inProcess?.release() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun MediaFormat.int(key: String): Int = if (containsKey(key)) getInteger(key) else 0

    private fun MediaFormat.long(key: String): Long = if (containsKey(key)) getLong(key) else 0L

    /**
     * Walks the packets of every range. Packets before a range's start are seek pre-roll: they still reach
     * [onPacket] with `inRange = false`, because a decoder needs them to rebuild its state.
     */
    private suspend inline fun forEachPacket(
        extractor: AudioDemuxer,
        format: MediaFormat,
        ranges: List<IndexedValue<Range>>,
        onSeek: () -> Unit,
        onPacket: (rangeIndex: Int, packet: ByteBuffer, timeUs: Long, inRange: Boolean) -> Unit,
    ) {
        var packet = ByteBuffer.allocateDirect(initialPacketCapacity(format))
        for ((rangeIndex, range) in ranges) {
            if (!currentCoroutineContext().isActive) return
            extractor.seekTo(range.startUs.coerceAtLeast(0L))
            onSeek()
            var skipped = false
            while (currentCoroutineContext().isActive) {
                val timeUs = extractor.sampleTime
                if (timeUs < 0L || timeUs > range.endUs) break
                if (timeUs < range.startUs - PRE_ROLL_US) {
                    skipped = true
                    if (!extractor.advance()) break
                    continue
                }
                if (skipped) {
                    onSeek()
                    skipped = false
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && extractor.sampleSize > packet.capacity()) {
                    packet = ByteBuffer.allocateDirect(extractor.sampleSize.toInt())
                }
                val size = extractor.readSampleData(packet, 0)
                if (size < 0) break
                packet.position(0).limit(size)
                onPacket(rangeIndex, packet, timeUs, timeUs >= range.startUs)
                extractor.advance()
            }
        }
    }

    private suspend fun readPcm(
        extractor: AudioDemuxer,
        format: MediaFormat,
        ranges: List<IndexedValue<Range>>,
        emit: (rangeIndex: Int, samples: ShortArray, count: Int, timeUs: Long) -> Unit,
    ) {
        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }
        val converter = PcmConverter(encoding)
        forEachPacket(extractor, format, ranges, onSeek = {}) { rangeIndex, packet, timeUs, inRange ->
            if (inRange) converter.convert(packet.order(ByteOrder.LITTLE_ENDIAN))?.let { count ->
                emit(rangeIndex, converter.samples, count, timeUs)
            }
        }
    }

    private suspend fun decodeInProcess(
        extractor: AudioDemuxer,
        format: MediaFormat,
        decoder: PacketDecoder,
        ranges: List<IndexedValue<Range>>,
        emit: (rangeIndex: Int, samples: ShortArray, count: Int, timeUs: Long) -> Unit,
    ) {
        var badPackets = 0
        forEachPacket(extractor, format, ranges, onSeek = decoder::reset) { rangeIndex, packet, timeUs, inRange ->
            try {
                decoder.decode(packet, timeUs) { samples, count ->
                    if (inRange) emit(rangeIndex, samples, count, timeUs)
                }
                badPackets = 0
            } catch (error: Exception) {
                if (++badPackets > MAX_BAD_PACKETS_IN_A_ROW) throw error
                decoder.reset()
            }
        }
    }

    private interface PacketDecoder {
        val channels: Int
        fun sampleRate(declared: Int): Int
        fun reset()
        fun decode(packet: ByteBuffer, timeUs: Long, emit: (samples: ShortArray, count: Int) -> Unit)
        fun release()
    }

    private class FfmpegPackets(private val decoder: InProcessAudioDecoder) : PacketDecoder {
        private val converter = PcmConverter(AudioFormat.ENCODING_PCM_16BIT)

        override val channels: Int get() = decoder.channelCount

        override fun sampleRate(declared: Int): Int = decoder.sampleRate.takeIf { it > 0 } ?: declared

        override fun reset() = decoder.flush()

        override fun decode(packet: ByteBuffer, timeUs: Long, emit: (ShortArray, Int) -> Unit) {
            val pcm = decoder.decode(packet, timeUs) ?: return
            converter.convert(pcm.order(ByteOrder.nativeOrder()))?.let { count -> emit(converter.samples, count) }
        }

        override fun release() = decoder.release()
    }

    /**
     * Vorbis and Opus through libvorbis and libopus. Android's Ogg extractor appends each Vorbis packet's page sample
     * count as four trailing bytes for its own decoder; [trailingBytes] strips them.
     */
    private class XiphPackets(private val decoder: XiphPacketDecoder, private val trailingBytes: Int) : PacketDecoder {
        override val channels: Int get() = decoder.channelCount

        override fun sampleRate(declared: Int): Int = declared

        override fun reset() = decoder.reset()

        override fun decode(packet: ByteBuffer, timeUs: Long, emit: (ShortArray, Int) -> Unit) {
            val size = packet.remaining() - trailingBytes
            if (size <= 0) return
            val count = decoder.decode(packet, size)
            if (count > 0) emit(decoder.samples, count)
        }

        override fun release() = decoder.close()
    }

    private fun openPacketDecoder(mime: String, format: MediaFormat): PacketDecoder? = when (mime) {
        MediaFormat.MIMETYPE_AUDIO_VORBIS -> {
            val identification = format.csd(0)
            val setup = format.csd(1)
            if (identification != null && setup != null) {
                XiphPacketDecoder.vorbis(identification, setup)?.let { XiphPackets(it, VORBIS_PAGE_SAMPLES_BYTES) }
            } else {
                null
            }
        }
        MediaFormat.MIMETYPE_AUDIO_OPUS -> format.csd(0)?.let(XiphPacketDecoder::opus)?.let { XiphPackets(it, 0) }
        else -> null
    } ?: InProcessAudioDecoder.create(format)?.let(::FfmpegPackets)

    private fun MediaFormat.csd(index: Int): ByteArray? = getByteBuffer("csd-$index")?.let { buffer ->
        ByteArray(buffer.remaining()).also { buffer.duplicate().get(it) }
    }

    private suspend fun decodeWithCodec(
        extractor: AudioDemuxer,
        decoder: MediaCodec,
        ranges: List<IndexedValue<Range>>,
        sink: SampleSink,
    ) {
        val bufferInfo = MediaCodec.BufferInfo()
        var converter: PcmConverter? = null
        var outputRate = 0
        var outputChannels = 0
        for ((rangeIndex, range) in ranges) {
            if (!currentCoroutineContext().isActive) return
            decoder.flush()
            extractor.seekTo(range.startUs.coerceAtLeast(0L))
            var inputDone = false
            var rangeDone = false
            while (!rangeDone && currentCoroutineContext().isActive) {
                // Every free input buffer is filled at once: handing the codec one frame per pass and then waiting
                var queued = 0
                while (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(0L)
                    if (inputIndex < 0) break
                    val inputBuffer = decoder.getInputBuffer(inputIndex) ?: break
                    val sampleSize = extractor.readSampleData(inputBuffer, 0)
                    if (sampleSize < 0 || extractor.sampleTime > range.endUs) {
                        decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, 0)
                        extractor.advance()
                        queued++
                    }
                }
                var outputIndex = decoder.dequeueOutputBuffer(bufferInfo, if (queued == 0) DEQUEUE_TIMEOUT_US else 0L)
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    converter = null
                    outputIndex = decoder.dequeueOutputBuffer(bufferInfo, 0L)
                }
                while (outputIndex >= 0 && !rangeDone) {
                    val time = bufferInfo.presentationTimeUs
                    val outputBuffer = decoder.getOutputBuffer(outputIndex)
                    if (outputBuffer != null && bufferInfo.size > 0 && time >= range.startUs && time <= range.endUs) {
                        val pcm = converter ?: decoder.outputFormat.let { output ->
                            outputRate = output.int(MediaFormat.KEY_SAMPLE_RATE)
                            outputChannels = output.int(MediaFormat.KEY_CHANNEL_COUNT)
                            val encoding = output.int(MediaFormat.KEY_PCM_ENCODING).takeIf { it != 0 }
                                ?: AudioFormat.ENCODING_PCM_16BIT
                            PcmConverter(encoding).also { converter = it }
                        }
                        outputBuffer.position(bufferInfo.offset).limit(bufferInfo.offset + bufferInfo.size)
                        pcm.convert(outputBuffer.slice().order(ByteOrder.nativeOrder()))?.let { count ->
                            sink.accept(rangeIndex, pcm.samples, count, outputRate, outputChannels, time)
                        }
                    }
                    decoder.releaseOutputBuffer(outputIndex, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || time > range.endUs) {
                        rangeDone = true
                    } else {
                        outputIndex = decoder.dequeueOutputBuffer(bufferInfo, 0L)
                    }
                }
            }
        }
    }

    private class PcmConverter(private val encoding: Int) {
        var samples = ShortArray(16_384)
            private set

        /** Sample count written to [samples], or null for an encoding this cannot read. */
        fun convert(buffer: ByteBuffer): Int? {
            val count = when (encoding) {
                AudioFormat.ENCODING_PCM_16BIT -> buffer.remaining() / 2
                AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> buffer.remaining() / 4
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> buffer.remaining() / 3
                AudioFormat.ENCODING_PCM_8BIT -> buffer.remaining()
                else -> return null
            }
            if (samples.size < count) samples = ShortArray(count)
            val out = samples
            when (encoding) {
                AudioFormat.ENCODING_PCM_16BIT -> buffer.asShortBuffer().get(out, 0, count)
                AudioFormat.ENCODING_PCM_FLOAT -> {
                    val floats = buffer.asFloatBuffer()
                    for (index in 0 until count) {
                        out[index] = (floats.get(index).coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                    }
                }
                AudioFormat.ENCODING_PCM_32BIT -> {
                    val ints = buffer.asIntBuffer()
                    for (index in 0 until count) out[index] = (ints.get(index) shr 16).toShort()
                }
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                    val base = buffer.position()
                    for (index in 0 until count) {
                        val offset = base + index * 3
                        out[index] = ((buffer.get(offset + 2).toInt() shl 8) or (buffer.get(offset + 1).toInt() and 0xFF)).toShort()
                    }
                }
                AudioFormat.ENCODING_PCM_8BIT -> {
                    val base = buffer.position()
                    for (index in 0 until count) out[index] = (((buffer.get(base + index).toInt() and 0xFF) - 128) shl 8).toShort()
                }
            }
            return count
        }
    }

    private companion object {
        const val DEQUEUE_TIMEOUT_US = 10_000L
        const val VORBIS_PAGE_SAMPLES_BYTES = 4
        const val MAX_BAD_PACKETS_IN_A_ROW = 64
        const val PRE_ROLL_US = 1_000_000L
        const val DEFAULT_PACKET_CAPACITY = 256 * 1_024

        fun initialPacketCapacity(format: MediaFormat): Int =
            if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                maxOf(format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE), 16 * 1_024)
            } else {
                DEFAULT_PACKET_CAPACITY
            }
    }
}
