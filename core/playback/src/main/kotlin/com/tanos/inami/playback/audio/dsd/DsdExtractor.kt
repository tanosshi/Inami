package com.tanos.inami.playback.audio.dsd

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.ParserException
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import com.tanos.inami.externalaudio.Dsd
import java.io.EOFException

internal data class DsdStreamInfo(
    val container: String,
    val dsdRateHz: Int,
    val channelCount: Int,
    val totalFrames: Long,
    val dataStart: Long,
    /** DSF stores channel blocks of this many bytes; 0 for DFF's byte interleaving. */
    val blockSize: Int,
    val lsbFirst: Boolean,
) {
    val durationUs: Long get() = frameToTimeUs(totalFrames)

    fun frameToTimeUs(frame: Long): Long = frame * 8L * C.MICROS_PER_SECOND / dsdRateHz

    fun bytesFor(frames: Long): Long = if (blockSize > 0) frames / blockSize * blockSize * channelCount else frames * channelCount
}

// DSF and DFF are normalised to byte-interleaved, MSB-first DSD. DST-compressed DSDIFF is
// reported as unsupported rather than played as noise.
@UnstableApi
class DsdExtractor : Extractor {
    private lateinit var output: ExtractorOutput
    private lateinit var track: TrackOutput
    private var info: DsdStreamInfo? = null
    private val scratch = ParsableByteArray()
    private var readBuffer = ByteArray(0)

    override fun sniff(input: ExtractorInput): Boolean {
        val header = ByteArray(16)
        if (!input.peekFully(header, 0, 16, true)) return false
        return isDsf(header) || isDff(header)
    }

    override fun init(output: ExtractorOutput) {
        this.output = output
        track = output.track(0, C.TRACK_TYPE_AUDIO)
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val stream = info ?: parseHeader(input).also { info = it; publish(it) }
        if (input.position < stream.dataStart) {
            seekPosition.position = stream.dataStart
            return Extractor.RESULT_SEEK
        }
        val frame = frameAt(stream, input.position - stream.dataStart)
        if (frame >= stream.totalFrames) return Extractor.RESULT_END_OF_INPUT
        val frames = framesPerSample(stream).coerceAtMost(stream.totalFrames - frame).toInt()
        val bytes = if (stream.blockSize > 0) {
            // A DSF read always covers whole block groups, including the padding of the last one.
            val groups = (frames + stream.blockSize - 1) / stream.blockSize
            groups * stream.blockSize * stream.channelCount
        } else {
            frames * stream.channelCount
        }
        if (readBuffer.size < bytes) readBuffer = ByteArray(bytes)
        try {
            input.readFully(readBuffer, 0, bytes)
        } catch (_: EOFException) {
            return Extractor.RESULT_END_OF_INPUT
        }
        val sampleBytes = frames * stream.channelCount
        scratch.reset(sampleBytes)
        val target = scratch.data
        if (stream.blockSize > 0) {
            interleaveDsf(stream, readBuffer, frames, target)
        } else {
            System.arraycopy(readBuffer, 0, target, 0, sampleBytes)
        }
        track.sampleData(scratch, sampleBytes)
        track.sampleMetadata(stream.frameToTimeUs(frame), C.BUFFER_FLAG_KEY_FRAME, sampleBytes, 0, null)
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) = Unit

    override fun release() = Unit

    private fun publish(stream: DsdStreamInfo) {
        val maxBytes = framesPerSample(stream).toInt() * stream.channelCount
        track.format(
            Format.Builder()
                .setSampleMimeType(Dsd.MIME_TYPE)
                .setCodecs(stream.container)
                .setSampleRate(stream.dsdRateHz)
                .setChannelCount(stream.channelCount)
                .setAverageBitrate(stream.dsdRateHz * stream.channelCount)
                .setPeakBitrate(stream.dsdRateHz * stream.channelCount)
                .setMaxInputSize(maxBytes)
                .build(),
        )
        output.seekMap(DsdSeekMap(stream))
    }

    private fun frameAt(stream: DsdStreamInfo, offset: Long): Long =
        if (stream.blockSize > 0) {
            offset / (stream.blockSize.toLong() * stream.channelCount) * stream.blockSize
        } else {
            offset / stream.channelCount
        }

    private fun framesPerSample(stream: DsdStreamInfo): Long {
        val target = stream.dsdRateHz / 8L / SAMPLES_PER_SECOND
        if (stream.blockSize <= 0) return target.coerceAtLeast(MIN_FRAMES_PER_SAMPLE)
        val groups = ((target + stream.blockSize / 2) / stream.blockSize).coerceAtLeast(1)
        return groups * stream.blockSize
    }

    private fun interleaveDsf(stream: DsdStreamInfo, source: ByteArray, frames: Int, target: ByteArray) {
        val channels = stream.channelCount
        val block = stream.blockSize
        var frame = 0
        var group = 0
        while (frame < frames) {
            val groupBase = group * block * channels
            val inGroup = minOf(block, frames - frame)
            for (i in 0 until inGroup) {
                val out = (frame + i) * channels
                for (c in 0 until channels) {
                    val value = source[groupBase + c * block + i].toInt() and 0xFF
                    target[out + c] = (if (stream.lsbFirst) BIT_REVERSE[value] else value).toByte()
                }
            }
            frame += inGroup
            group++
        }
    }

    private fun parseHeader(input: ExtractorInput): DsdStreamInfo {
        val head = ByteArray(16)
        input.peekFully(head, 0, 16)
        return when {
            isDsf(head) -> parseDsf(input)
            isDff(head) -> parseDff(input)
            else -> throw ParserException.createForMalformedContainer("Not a DSD file", null)
        }
    }

    private fun parseDsf(input: ExtractorInput): DsdStreamInfo {
        val header = ParsableByteArray(DSF_HEADER_BYTES)
        input.readFully(header.data, 0, DSF_HEADER_BYTES)
        header.skipBytes(28) // "DSD " chunk: id, size, file size, metadata pointer
        if (header.readString(4) != "fmt ") throw malformed("DSF fmt chunk missing")
        header.skipBytes(8 + 4) // chunk size, format version
        if (header.readLittleEndianInt() != 0) throw unsupported("DSF format is not raw DSD")
        header.skipBytes(4) // channel type
        val channels = header.readLittleEndianInt()
        val rate = header.readLittleEndianInt()
        val bitsPerSample = header.readLittleEndianInt()
        val samplesPerChannel = header.readLittleEndianLong()
        val blockSize = header.readLittleEndianInt()
        header.skipBytes(4)
        if (header.readString(4) != "data") throw malformed("DSF data chunk missing")
        header.skipBytes(8)
        validate(channels, rate)
        if (blockSize <= 0) throw malformed("DSF block size $blockSize")
        return DsdStreamInfo(
            container = Dsd.CODECS_DSF,
            dsdRateHz = rate,
            channelCount = channels,
            totalFrames = samplesPerChannel / 8,
            dataStart = input.position,
            blockSize = blockSize,
            lsbFirst = bitsPerSample == 1,
        )
    }

    private fun parseDff(input: ExtractorInput): DsdStreamInfo {
        val chunk = ParsableByteArray(12)
        input.skipFully(16) // FRM8, size, form type "DSD " (checked by sniff)
        var rate = 0
        var channels = 0
        var compression = "DSD "
        while (true) {
            chunk.position = 0
            input.readFully(chunk.data, 0, 12)
            val id = chunk.readString(4)
            val size = chunk.readLong()
            when (id) {
                "PROP" -> {
                    val body = ParsableByteArray(size.toInt())
                    input.readFully(body.data, 0, size.toInt())
                    body.skipBytes(4) // "SND "
                    while (body.bytesLeft() >= 12) {
                        val subId = body.readString(4)
                        val subSize = body.readLong().toInt()
                        val start = body.position
                        when (subId) {
                            "FS  " -> rate = body.readInt()
                            "CHNL" -> channels = body.readUnsignedShort()
                            "CMPR" -> compression = body.readString(4)
                        }
                        body.position = (start + subSize + (subSize and 1)).coerceAtMost(body.limit())
                    }
                }
                "DSD " -> {
                    validate(channels, rate)
                    return DsdStreamInfo(
                        container = Dsd.CODECS_DFF,
                        dsdRateHz = rate,
                        channelCount = channels,
                        totalFrames = size / channels,
                        dataStart = input.position,
                        blockSize = 0,
                        lsbFirst = false,
                    )
                }
                "DST " -> throw unsupported("DST-compressed DSDIFF is not supported")
                else -> input.skipFully((size + (size and 1)).toInt())
            }
            if (compression != "DSD ") throw unsupported("DSDIFF compression $compression is not supported")
        }
    }

    private fun validate(channels: Int, rate: Int) {
        if (channels !in 1..8) throw malformed("DSD channel count $channels")
        if (Dsd.multiple(rate) == 0) throw unsupported("DSD rate $rate Hz")
    }

    private class DsdSeekMap(private val stream: DsdStreamInfo) : SeekMap {
        override fun isSeekable(): Boolean = true

        override fun getDurationUs(): Long = stream.durationUs

        override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
            var frame = (timeUs.coerceAtLeast(0) * stream.dsdRateHz / 8 / C.MICROS_PER_SECOND)
                .coerceAtMost((stream.totalFrames - 1).coerceAtLeast(0))
            if (stream.blockSize > 0) frame = frame / stream.blockSize * stream.blockSize
            return SeekMap.SeekPoints(SeekPoint(stream.frameToTimeUs(frame), stream.dataStart + stream.bytesFor(frame)))
        }
    }

    companion object {
        private const val DSF_HEADER_BYTES = 28 + 52 + 12
        private const val SAMPLES_PER_SECOND = 50
        private const val MIN_FRAMES_PER_SAMPLE = 1_024L

        private val BIT_REVERSE = IntArray(256) { value ->
            var reversed = 0
            for (bit in 0 until 8) if (value and (1 shl bit) != 0) reversed = reversed or (0x80 ushr bit)
            reversed
        }

        private fun isDsf(head: ByteArray): Boolean =
            head[0] == 'D'.code.toByte() && head[1] == 'S'.code.toByte() && head[2] == 'D'.code.toByte() &&
                head[3] == ' '.code.toByte()

        private fun isDff(head: ByteArray): Boolean =
            String(head, 0, 4, Charsets.US_ASCII) == "FRM8" && String(head, 12, 4, Charsets.US_ASCII) == "DSD "

        private fun malformed(message: String) = ParserException.createForMalformedContainer(message, null)

        private fun unsupported(message: String) = ParserException.createForUnsupportedContainerFeature(message)
    }
}
