package com.tanos.inami.data.analysis

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DsdPcmReaderTest {
    private val rate = 2_822_400
    private val bytesPerChannel = rate / 8 * 3

    @Test
    fun `dsf header gives channels, length and the 44_1 kHz family`() {
        val reader = open(dsf(channels = 2))
        assertEquals(2, reader.channels)
        assertEquals(44_100, reader.pcmRateHz)
        assertEquals(3_000_000L, reader.durationUs)
    }

    @Test
    fun `dsdiff header gives channels and length`() {
        val reader = open(dff(channels = 2, compression = "DSD "))
        assertEquals(2, reader.channels)
        assertEquals(3_000_000L, reader.durationUs)
    }

    @Test(expected = UnsupportedAudioException::class)
    fun `dst compressed dsdiff is refused as unsupported`() {
        open(dff(channels = 2, compression = "DST "))
    }

    @Test(expected = UnsupportedAudioException::class)
    fun `a rate that is no dsd multiple is refused as unsupported`() {
        open(dsf(channels = 2, dsdRate = 1_000_000))
    }

    @Test
    fun `only dsf and dsdiff headers are taken for dsd`() {
        assertTrue(DsdPcmReader.isDsd(dsf(channels = 1), 16))
        assertTrue(DsdPcmReader.isDsd(dff(channels = 1, compression = "DSD "), 16))
        assertFalse(DsdPcmReader.isDsd("RIFF....WAVEfmt ".toByteArray(), 16))
        assertFalse(DsdPcmReader.isDsd(ByteArray(8), 8))
    }

    private fun open(bytes: ByteArray): DsdPcmReader {
        val file = File.createTempFile("dsd", ".bin").apply { deleteOnExit(); writeBytes(bytes) }
        return DsdPcmReader.open(RandomAccessFile(file, "r").channel)
    }

    private fun dsf(channels: Int, dsdRate: Int = rate): ByteArray {
        val block = 4_096
        val data = (bytesPerChannel + block - 1) / block * block * channels
        val buffer = ByteBuffer.allocate(92 + data).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("DSD ".toByteArray()).putLong(28).putLong(92L + data).putLong(0)
        buffer.put("fmt ".toByteArray()).putLong(52).putInt(1).putInt(0).putInt(2).putInt(channels)
        buffer.putInt(dsdRate).putInt(1).putLong(bytesPerChannel * 8L).putInt(block).putInt(0)
        buffer.put("data".toByteArray()).putLong(12L + data)
        return buffer.array()
    }

    private fun dff(channels: Int, compression: String): ByteArray {
        val prop = ByteBuffer.allocate(4 + 16 + 14 + 12 + 4).order(ByteOrder.BIG_ENDIAN)
        prop.put("SND ".toByteArray())
        prop.put("FS  ".toByteArray()).putLong(4).putInt(rate)
        prop.put("CHNL".toByteArray()).putLong(2).putShort(channels.toShort())
        prop.put("CMPR".toByteArray()).putLong(4).put(compression.toByteArray())
        val sound = bytesPerChannel * channels
        val body = ByteBuffer.allocate(4 + 12 + prop.capacity() + 12 + sound).order(ByteOrder.BIG_ENDIAN)
        body.put("DSD ".toByteArray())
        body.put("PROP".toByteArray()).putLong(prop.capacity().toLong()).put(prop.array())
        body.put(compression.toByteArray()).putLong(sound.toLong())
        return ByteBuffer.allocate(12 + body.capacity()).order(ByteOrder.BIG_ENDIAN)
            .put("FRM8".toByteArray()).putLong(body.capacity().toLong()).put(body.array()).array()
    }
}
