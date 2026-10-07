package com.tanos.inami.data.scan

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DsdTagReaderTest {
    @Test
    fun readsDsfHeaderAndId3Tag() {
        val art = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
        val tag = id3v23(
            frame("TIT2", text("Kind of Blue")),
            frame("TPE1", text("Miles Davis")),
            frame("TALB", text("Kind of Blue (SACD)")),
            frame("TRCK", text("2/5")),
            frame("TYER", text("1959")),
            frame("TXXX", byteArrayOf(0) + "REPLAYGAIN_TRACK_GAIN".toByteArray() + byteArrayOf(0) + "-4.20 dB".toByteArray()),
            frame("APIC", byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + art),
        )
        val audioBytes = 4_096 * 2
        val metadataOffset = 92L + audioBytes
        val header = ByteBuffer.allocate(92).order(ByteOrder.LITTLE_ENDIAN)
        header.put("DSD ".toByteArray()).putLong(28).putLong(metadataOffset + tag.size).putLong(metadataOffset)
        header.put("fmt ".toByteArray()).putLong(52).putInt(1).putInt(0).putInt(2).putInt(2)
            .putInt(5_644_800).putInt(1).putLong(5_644_800L * 3).putInt(4_096).putInt(0)
        header.put("data".toByteArray()).putLong(12L + audioBytes)

        val tags = read(header.array() + ByteArray(audioBytes) + tag)!!
        assertEquals("dsf", tags.container)
        assertEquals(5_644_800, tags.dsdRateHz)
        assertEquals(3_000L, tags.durationMs)
        assertEquals("Kind of Blue", tags.title)
        assertEquals("Miles Davis", tags.artist)
        assertEquals("Kind of Blue (SACD)", tags.album)
        assertEquals(2, tags.trackNumber)
        assertEquals(1959, tags.year)
        assertEquals(-4.2, tags.trackGainDb!!, 1e-9)
        assertArrayEquals(art, tags.artwork)
        assertEquals("audio/x-dsf", tags.mimeType)
    }

    @Test
    fun readsDffPropertiesAndDiinTitle() {
        val rate = 2_822_400
        val fs = ByteBuffer.allocate(16).put("FS  ".toByteArray()).putLong(4).putInt(rate).array()
        val chnl = ByteBuffer.allocate(14).put("CHNL".toByteArray()).putLong(2).putShort(2).array()
        val propBody = "SND ".toByteArray() + fs + chnl
        val prop = ByteBuffer.allocate(12).put("PROP".toByteArray()).putLong(propBody.size.toLong()).array() + propBody
        val audio = ByteArray(rate / 8 * 2) // one second, stereo
        val dsd = ByteBuffer.allocate(12).put("DSD ".toByteArray()).putLong(audio.size.toLong()).array() + audio
        val title = "Take Five".toByteArray()
        val diti = ByteBuffer.allocate(16).put("DITI".toByteArray()).putLong(4L + title.size).putInt(title.size).array() + title + byteArrayOf(0)
        val diin = ByteBuffer.allocate(12).put("DIIN".toByteArray()).putLong(diti.size.toLong()).array() + diti
        val body = "DSD ".toByteArray() + prop + dsd + diin
        val file = ByteBuffer.allocate(12).put("FRM8".toByteArray()).putLong(body.size.toLong()).array() + body

        val tags = read(file)!!
        assertEquals("dff", tags.container)
        assertEquals(rate, tags.dsdRateHz)
        assertEquals(1_000L, tags.durationMs)
        assertEquals("Take Five", tags.title)
    }

    @Test
    fun ignoresNonDsdFiles() {
        assertNull(read("fLaC".toByteArray() + ByteArray(64)))
    }

    private fun read(bytes: ByteArray): DsdFileTags? {
        val file = File.createTempFile("dsd", ".bin").apply { writeBytes(bytes); deleteOnExit() }
        return RandomAccessFile(file, "r").use { DsdTagReader.read(it.channel) }
    }

    private fun text(value: String) = byteArrayOf(0) + value.toByteArray(Charsets.ISO_8859_1)

    private fun frame(id: String, data: ByteArray): ByteArray =
        ByteBuffer.allocate(10).put(id.toByteArray()).putInt(data.size).putShort(0).array() + data

    private fun id3v23(vararg frames: ByteArray): ByteArray {
        val body = frames.fold(ByteArray(0)) { acc, frame -> acc + frame }
        val size = body.size
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0,
            (size shr 21 and 0x7F).toByte(), (size shr 14 and 0x7F).toByte(),
            (size shr 7 and 0x7F).toByte(), (size and 0x7F).toByte(),
        )
        return header + body
    }
}
