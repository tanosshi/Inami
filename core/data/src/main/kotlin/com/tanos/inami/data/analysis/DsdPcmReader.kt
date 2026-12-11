package com.tanos.inami.data.analysis

import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.externalaudio.NativeDsdConverter
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * DSF and DSDIFF for offline analysis, which MediaExtractor cannot open. Reads only the requested time ranges straight
 * from the file and turns them into 16-bit PCM through the same converter playback uses, unboosted like the default
 * playback path so loudness lands on the scale the listener hears.
 */
internal class DsdPcmReader private constructor(
    private val file: FileChannel,
    private val stream: Stream,
) {
    data class Stream(
        val dsdRateHz: Int,
        val channels: Int,
        val totalFrames: Long,
        val dataStart: Long,
        val blockSize: Int,
        val lsbFirst: Boolean,
    ) {
        val durationUs: Long get() = totalFrames * 8L * 1_000_000L / dsdRateHz
    }

    val pcmRateHz: Int = if (stream.dsdRateHz % 44_100 == 0) 44_100 else 48_000
    val channels: Int get() = stream.channels
    val durationUs: Long get() = stream.durationUs

    private val bytesPerOutput = stream.dsdRateHz / pcmRateHz / 8

    fun read(
        ranges: List<IndexedValue<PcmDecoder.Range>>,
        isActive: () -> Boolean,
        onSamples: (rangeIndex: Int, samples: ShortArray, count: Int) -> Unit,
    ) {
        val converter = NativeDsdConverter.create(stream.dsdRateHz, stream.channels, pcmRateHz, false)
            ?: throw IOException("DSD converter unavailable")
        try {
            val chunkFrames = if (stream.blockSize > 0) stream.blockSize * DSF_BLOCKS_PER_READ else DFF_FRAMES_PER_READ
            val raw = ByteBuffer.allocateDirect(chunkFrames * stream.channels)
            val interleaved = ByteBuffer.allocateDirect(chunkFrames * stream.channels)
            val output = NativeDsdConverter.allocateOutput(converter.outputCapacity(chunkFrames), stream.channels)
            var pcm = ShortArray(output.capacity() / FLOAT_BYTES)
            for ((rangeIndex, range) in ranges) {
                if (!isActive()) return
                val requested = frameAt(range.startUs)
                var frame = if (stream.blockSize > 0) requested / stream.blockSize * stream.blockSize else requested
                val end = frameAt(range.endUs).coerceAtMost(stream.totalFrames)
                var skipOutput = ((requested - frame) / bytesPerOutput).toInt()
                converter.reset()
                while (frame < end && isActive()) {
                    val frames = minOf(chunkFrames.toLong(), end - frame).toInt()
                    val bytes = readFrames(frame, frames, raw, interleaved) ?: break
                    output.clear()
                    val produced = converter.convert(bytes, 0, frames, output)
                    val floats = output.asFloatBuffer()
                    val drop = minOf(skipOutput, produced)
                    skipOutput -= drop
                    val count = (produced - drop) * stream.channels
                    if (count > 0) {
                        if (pcm.size < count) pcm = ShortArray(count)
                        val base = drop * stream.channels
                        for (index in 0 until count) {
                            val value = floats.get(base + index).coerceIn(-1f, 1f) * Short.MAX_VALUE
                            pcm[index] = value.toInt().toShort()
                        }
                        onSamples(rangeIndex, pcm, count)
                    }
                    frame += frames
                }
            }
        } finally {
            converter.close()
        }
    }

    private fun frameAt(timeUs: Long): Long =
        (timeUs.coerceAtLeast(0L) * stream.dsdRateHz / 8L / 1_000_000L).coerceIn(0L, stream.totalFrames)

    private fun readFrames(frame: Long, frames: Int, raw: ByteBuffer, interleaved: ByteBuffer): ByteBuffer? {
        val channels = stream.channels
        val bytes = if (stream.blockSize > 0) {
            (frames + stream.blockSize - 1) / stream.blockSize * stream.blockSize * channels
        } else {
            frames * channels
        }
        raw.clear().limit(bytes)
        val offset = if (stream.blockSize > 0) {
            stream.dataStart + frame / stream.blockSize * stream.blockSize * channels
        } else {
            stream.dataStart + frame * channels
        }
        var position = offset
        while (raw.hasRemaining()) {
            val read = file.read(raw, position)
            if (read <= 0) break
            position += read
        }
        if (raw.position() < bytes) return null
        raw.flip()
        if (stream.blockSize <= 0) return raw
        interleaved.clear().limit(frames * channels)
        val block = stream.blockSize
        for (index in 0 until frames) {
            val groupBase = index / block * block * channels
            val inBlock = index % block
            for (channel in 0 until channels) {
                val value = raw.get(groupBase + channel * block + inBlock).toInt() and 0xFF
                interleaved.put(index * channels + channel, (if (stream.lsbFirst) BIT_REVERSE[value] else value).toByte())
            }
        }
        return interleaved
    }

    companion object {
        private const val FLOAT_BYTES = 4
        private const val DSF_BLOCKS_PER_READ = 8
        private const val DFF_FRAMES_PER_READ = 32_768
        private const val DSF_HEADER_BYTES = 92

        private val BIT_REVERSE = IntArray(256) { value ->
            var reversed = 0
            for (bit in 0 until 8) if (value and (1 shl bit) != 0) reversed = reversed or (0x80 ushr bit)
            reversed
        }

        fun isDsd(head: ByteArray, size: Int): Boolean {
            if (size < 16) return false
            val id = String(head, 0, 4, Charsets.US_ASCII)
            return id == "DSD " || (id == "FRM8" && String(head, 12, 4, Charsets.US_ASCII) == "DSD ")
        }

        /** Parses the header; throws [UnsupportedAudioException] for DST compression and rates or layouts it cannot read. */
        fun open(file: FileChannel): DsdPcmReader {
            val head = ByteBuffer.allocate(16)
            file.read(head, 0)
            val id = String(head.array(), 0, 4, Charsets.US_ASCII)
            val stream = if (id == "DSD ") parseDsf(file) else parseDff(file)
            if (stream.channels !in 1..8) throw UnsupportedAudioException("DSD channel count ${stream.channels}")
            if (Dsd.multiple(stream.dsdRateHz) == 0) throw UnsupportedAudioException("DSD rate ${stream.dsdRateHz} Hz")
            return DsdPcmReader(file, stream)
        }

        private fun parseDsf(file: FileChannel): Stream {
            val header = ByteBuffer.allocate(DSF_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            readFully(file, header, 0)
            if (ascii(header, 28) != "fmt ") throw IOException("DSF fmt chunk missing")
            if (header.getInt(44) != 0) throw UnsupportedAudioException("DSF format is not raw DSD")
            val blockSize = header.getInt(72)
            if (ascii(header, 80) != "data" || blockSize <= 0) throw IOException("DSF data chunk missing")
            return Stream(
                dsdRateHz = header.getInt(56),
                channels = header.getInt(52),
                totalFrames = header.getLong(64) / 8,
                dataStart = DSF_HEADER_BYTES.toLong(),
                blockSize = blockSize,
                lsbFirst = header.getInt(60) == 1,
            )
        }

        private fun parseDff(file: FileChannel): Stream {
            var position = 16L
            var rate = 0
            var channels = 0
            var compression = "DSD "
            val chunk = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
            while (position < file.size()) {
                chunk.clear()
                readFully(file, chunk, position)
                val id = ascii(chunk, 0)
                val size = chunk.getLong(4)
                if (size < 0) throw IOException("DSDIFF chunk $id has a negative size")
                val body = position + 12
                when (id) {
                    "PROP" -> {
                        val prop = ByteBuffer.allocate(size.toInt().coerceAtMost(MAX_PROP_BYTES)).order(ByteOrder.BIG_ENDIAN)
                        readFully(file, prop, body)
                        var at = 4
                        while (at + 12 <= prop.limit()) {
                            val subId = ascii(prop, at)
                            val subSize = prop.getLong(at + 4).toInt()
                            val start = at + 12
                            when (subId) {
                                "FS  " -> rate = prop.getInt(start)
                                "CHNL" -> channels = prop.getShort(start).toInt() and 0xFFFF
                                "CMPR" -> compression = ascii(prop, start)
                            }
                            at = start + subSize + (subSize and 1)
                        }
                        if (compression != "DSD ") throw UnsupportedAudioException("DSDIFF compression $compression")
                    }
                    "DSD " -> {
                        if (channels <= 0) throw IOException("DSDIFF has no channel count")
                        return Stream(rate, channels, size / channels, body, blockSize = 0, lsbFirst = false)
                    }
                    "DST " -> throw UnsupportedAudioException("DST-compressed DSDIFF")
                }
                position = body + size + (size and 1)
            }
            throw IOException("DSDIFF has no sound data")
        }

        private fun readFully(file: FileChannel, buffer: ByteBuffer, position: Long) {
            var at = position
            while (buffer.hasRemaining()) {
                val read = file.read(buffer, at)
                if (read <= 0) throw IOException("DSD header ends early")
                at += read
            }
        }

        private fun ascii(buffer: ByteBuffer, at: Int): String =
            String(ByteArray(4) { buffer.get(at + it) }, Charsets.US_ASCII)

        private const val MAX_PROP_BYTES = 64 * 1_024
    }
}

/** A file the analyzer will never be able to read, so retrying it only wastes battery. */
class UnsupportedAudioException(message: String, cause: Throwable? = null) : IOException(message, cause)
