package com.tanos.inami.playback.audio.dsd

import androidx.media3.extractor.Extractor
import androidx.media3.extractor.PositionHolder
import androidx.media3.test.utils.FakeExtractorInput
import androidx.media3.test.utils.FakeExtractorOutput
import com.tanos.inami.externalaudio.Dsd
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DsdExtractorTest {
    private val rate = 2_822_400

    @Test
    fun dsf_isReinterleavedAndBitReversed() {
        val block = 4_096
        val frames = block + 100 // second block group is partial
        val left = ByteArray(frames) { (it and 0xFF).toByte() }
        val right = ByteArray(frames) { 0x01 }
        val file = dsf(left, right, block)

        val output = extract(file)
        val track = output.trackOutputs.valueAt(0)
        val format = track.lastFormat!!
        assertEquals(Dsd.MIME_TYPE, format.sampleMimeType)
        assertEquals(Dsd.CODECS_DSF, format.codecs)
        assertEquals(rate, format.sampleRate)
        assertEquals(2, format.channelCount)

        val data = (0 until track.sampleCount).fold(ByteArrayOutputStream()) { out, index ->
            out.apply { write(track.getSampleData(index)) }
        }.toByteArray()
        assertEquals(frames * 2, data.size)
        // LSB-first 0x01 becomes MSB-first 0x80; channel bytes alternate L, R.
        assertEquals(0x80.toByte(), data[1])
        assertEquals(reverse(5), data[10])
        assertEquals(reverse(block + 7 and 0xFF), data[(block + 7) * 2])
        assertEquals(frames.toLong() * 8 * 1_000_000 / rate, output.seekMap!!.durationUs)
    }

    @Test
    fun dsf_seekPointsAlignToBlockGroups() {
        val block = 4_096
        val file = dsf(ByteArray(block * 3), ByteArray(block * 3), block)
        val output = extract(file)
        val seekPoints = output.seekMap!!.getSeekPoints(output.seekMap!!.durationUs / 2)
        val headerBytes = 92L
        val position = seekPoints.first.position - headerBytes
        assertEquals(0L, position % (block * 2))
        assertTrue(seekPoints.first.timeUs <= output.seekMap!!.durationUs / 2)
    }

    @Test
    fun dff_passesByteInterleavedDataThrough() {
        val audio = ByteArray(2_000) { (it * 7).toByte() }
        val output = extract(dff(audio, channels = 2))
        val track = output.trackOutputs.valueAt(0)
        assertEquals(Dsd.CODECS_DFF, track.lastFormat!!.codecs)
        val data = (0 until track.sampleCount).fold(ByteArrayOutputStream()) { out, index ->
            out.apply { write(track.getSampleData(index)) }
        }.toByteArray()
        assertArrayEquals(audio, data)
    }

    @Test
    fun sniffRejectsOtherFiles() {
        val input = FakeExtractorInput.Builder().setData("fLaC0000000000000000".toByteArray()).build()
        assertFalse(DsdExtractor().sniff(input))
    }

    private fun extract(file: ByteArray): FakeExtractorOutput {
        val extractor = DsdExtractor()
        val output = FakeExtractorOutput()
        extractor.init(output)
        val input = FakeExtractorInput.Builder().setData(file).build()
        assertTrue(extractor.sniff(input))
        input.resetPeekPosition()
        val holder = PositionHolder()
        while (true) {
            when (extractor.read(input, holder)) {
                Extractor.RESULT_END_OF_INPUT -> return output
                Extractor.RESULT_SEEK -> input.setPosition(holder.position.toInt())
            }
        }
    }

    private fun reverse(value: Int): Byte {
        var out = 0
        for (bit in 0 until 8) if (value and (1 shl bit) != 0) out = out or (0x80 ushr bit)
        return out.toByte()
    }

    private fun dsf(left: ByteArray, right: ByteArray, block: Int): ByteArray {
        val frames = left.size
        val groups = (frames + block - 1) / block
        val data = ByteArray(groups * block * 2)
        for (g in 0 until groups) {
            for (i in 0 until block) {
                val frame = g * block + i
                if (frame >= frames) break
                data[g * block * 2 + i] = left[frame]
                data[g * block * 2 + block + i] = right[frame]
            }
        }
        val header = ByteBuffer.allocate(92).order(ByteOrder.LITTLE_ENDIAN)
        header.put("DSD ".toByteArray()).putLong(28).putLong(92L + data.size).putLong(0)
        header.put("fmt ".toByteArray()).putLong(52).putInt(1).putInt(0).putInt(2).putInt(2)
            .putInt(rate).putInt(1).putLong(frames * 8L).putInt(block).putInt(0)
        header.put("data".toByteArray()).putLong(12L + data.size)
        return header.array() + data
    }

    private fun dff(audio: ByteArray, channels: Int): ByteArray {
        val fs = ByteBuffer.allocate(16).put("FS  ".toByteArray()).putLong(4).putInt(rate).array()
        val chnl = ByteBuffer.allocate(14).put("CHNL".toByteArray()).putLong(2).putShort(channels.toShort()).array()
        val cmpr = ByteBuffer.allocate(18).put("CMPR".toByteArray()).putLong(6).put("DSD ".toByteArray())
            .put(0).put(0).array()
        val propBody = "SND ".toByteArray() + fs + chnl + cmpr
        val prop = ByteBuffer.allocate(12).put("PROP".toByteArray()).putLong(propBody.size.toLong()).array() + propBody
        val dsd = ByteBuffer.allocate(12).put("DSD ".toByteArray()).putLong(audio.size.toLong()).array() + audio
        val body = "DSD ".toByteArray() + prop + dsd
        return ByteBuffer.allocate(12).put("FRM8".toByteArray()).putLong(body.size.toLong()).array() + body
    }
}
