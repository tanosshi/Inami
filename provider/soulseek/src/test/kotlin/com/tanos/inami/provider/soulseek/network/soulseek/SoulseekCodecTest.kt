package com.tanos.inami.provider.soulseek.network.soulseek

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream

class SoulseekCodecTest {

    @Test
    fun `login request uses Soulseek framing and credential hash`() {
        val output = ByteArrayOutputStream()

        SoulseekCodec.writeLogin(output, username = "alice", password = "secret")

        val bytes = output.toByteArray()
        val frameLength = bytes.intLeAt(0)
        assertEquals(bytes.size - 4, frameLength)
        val reader = TestReader(bytes.copyOfRange(4, bytes.size))
        assertEquals(SoulseekCodec.LOGIN, reader.readInt())
        assertEquals("alice", reader.readString())
        assertEquals("secret", reader.readString())
        assertEquals(SoulseekCodec.MAJOR_VERSION, reader.readInt())
        assertEquals("c4e31313222cf05fcdd1fc068af5570e", reader.readString())
        assertEquals(SoulseekCodec.MINOR_VERSION, reader.readInt())
        assertFalse(reader.hasRemaining())
    }

    @Test
    fun `rejected login exposes server message`() {
        val frame = ByteArrayOutputStream().apply {
            writeIntLe(SoulseekCodec.LOGIN)
            write(0)
            writeString("Invalid pass")
        }.toByteArray()

        val error = assertThrows(SoulseekLoginException::class.java) {
            SoulseekCodec.parseLogin(frame)
        }

        assertEquals("Invalid pass", error.message)
    }

    @Test
    fun `compressed peer search response returns audio results`() {
        val token = 42
        val payload = ByteArrayOutputStream().apply {
            writeString("peer-user")
            writeIntLe(token)
            writeIntLe(2)
            writeFile("Music\\Track.mp3", 12_345_678, "mp3", bitrate = 320, duration = 245)
            writeFile("Music\\Cover.jpg", 123_456, "jpg", bitrate = null, duration = null)
            write(1)
            writeIntLe(1_000_000)
            writeIntLe(0)
        }.toByteArray()
        val compressed = ByteArrayOutputStream().also { output ->
            DeflaterOutputStream(output).use { it.write(payload) }
        }.toByteArray()
        val frame = ByteArrayOutputStream().apply {
            writeIntLe(SoulseekCodec.PEER_SEARCH_RESPONSE)
            write(compressed)
        }.toByteArray()

        val response = SoulseekCodec.parseSearchResponse(frame)

        requireNotNull(response)
        assertEquals("peer-user", response.username)
        assertEquals(token, response.token)
        assertEquals(1, response.items.size)
        with(response.items.single()) {
            assertEquals("Music\\Track.mp3", fileName)
            assertEquals(12_345_678, sizeBytes)
            assertEquals(320, bitrateKbps)
            assertEquals(245, durationSeconds)
            assertTrue(freeUploadSlot)
            assertEquals(1_000_000L, uploadSpeedBytesPerSecond)
            assertEquals(0, queueLength)
        }
    }

    private fun ByteArrayOutputStream.writeFile(
        fileName: String,
        size: Long,
        extension: String,
        bitrate: Int?,
        duration: Int?,
    ) {
        write(1)
        writeString(fileName)
        writeLongLe(size)
        writeString(extension)
        val attributes = listOfNotNull(
            bitrate?.let { 0 to it },
            duration?.let { 1 to it },
        )
        writeIntLe(attributes.size)
        attributes.forEach { (type, value) ->
            writeIntLe(type)
            writeIntLe(value)
        }
    }

    private fun ByteArrayOutputStream.writeString(value: String) {
        val bytes = value.toByteArray()
        writeIntLe(bytes.size)
        write(bytes)
    }

    private fun ByteArrayOutputStream.writeLongLe(value: Long) {
        writeIntLe(value.toInt())
        writeIntLe((value ushr 32).toInt())
    }

    private fun ByteArrayOutputStream.writeIntLe(value: Int) {
        write(value and 0xff)
        write(value ushr 8 and 0xff)
        write(value ushr 16 and 0xff)
        write(value ushr 24 and 0xff)
    }

    private fun ByteArray.intLeAt(offset: Int): Int =
        (this[offset].toInt() and 0xff) or
            ((this[offset + 1].toInt() and 0xff) shl 8) or
            ((this[offset + 2].toInt() and 0xff) shl 16) or
            ((this[offset + 3].toInt() and 0xff) shl 24)

    private class TestReader(private val bytes: ByteArray) {
        private var position = 0

        fun readInt(): Int {
            val value = (bytes[position].toInt() and 0xff) or
                ((bytes[position + 1].toInt() and 0xff) shl 8) or
                ((bytes[position + 2].toInt() and 0xff) shl 16) or
                ((bytes[position + 3].toInt() and 0xff) shl 24)
            position += 4
            return value
        }

        fun readString(): String {
            val length = readInt()
            return bytes.copyOfRange(position, position + length).toString(Charsets.UTF_8)
                .also { position += length }
        }

        fun hasRemaining(): Boolean = position < bytes.size
    }
}
