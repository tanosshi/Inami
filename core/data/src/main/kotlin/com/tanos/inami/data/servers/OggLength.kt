package com.tanos.inami.data.servers

import java.net.HttpURLConnection
import java.net.URL

/** The length of an Opus or Vorbis file on another device, which Android's reader only knows for local files. */
internal object OggLength {
    private const val HEAD_BYTES = 512
    private const val TAIL_BYTES = 64 * 1024
    private const val TIMEOUT_MS = 10_000
    private const val OPUS_RATE = 48_000L
    private val PAGE = "OggS".toByteArray()
    private val OPUS = "OpusHead".toByteArray()
    private val VORBIS = "vorbis".toByteArray()

    fun isOgg(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in setOf("opus", "ogg", "oga")

    /** 0 when the file doesn't say. */
    fun read(url: String, sizeBytes: Long): Long = runCatching {
        val head = bytes(url, 0, HEAD_BYTES.toLong() - 1) ?: return 0L
        val tail = bytes(url, (sizeBytes - TAIL_BYTES).coerceAtLeast(0), sizeBytes - 1) ?: return 0L
        durationMs(head, tail)
    }.getOrDefault(0L)

    /** The last page carries the number of samples up to its end; the first one says how many make a second. */
    fun durationMs(head: ByteArray, tail: ByteArray): Long {
        val opus = head.indexOf(OPUS)
        val vorbis = head.indexOf(VORBIS)
        val (rate, skipped) = when {
            opus >= 0 -> OPUS_RATE to head.littleEndian(opus + 10, 2)
            vorbis >= 0 -> head.littleEndian(vorbis + 11, 4) to 0L
            else -> return 0L
        }
        val page = tail.lastIndexOf(PAGE)
        if (page < 0 || rate <= 0L) return 0L
        return ((tail.littleEndian(page + 6, 8) - skipped) * 1_000 / rate).coerceAtLeast(0L)
    }

    private fun bytes(url: String, from: Long, to: Long): ByteArray? {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("Range", "bytes=$from-$to")
            // Without ranges the answer would be the whole file.
            if (connection.responseCode != HttpURLConnection.HTTP_PARTIAL) return null
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    private fun ByteArray.littleEndian(at: Int, count: Int): Long {
        if (at + count > size) return 0L
        return (count - 1 downTo 0).fold(0L) { value, i -> (value shl 8) or (this[at + i].toLong() and 0xFF) }
    }

    private fun ByteArray.matches(part: ByteArray, at: Int) = part.indices.all { this[at + it] == part[it] }

    private fun ByteArray.indexOf(part: ByteArray): Int = (0..size - part.size).firstOrNull { matches(part, it) } ?: -1

    private fun ByteArray.lastIndexOf(part: ByteArray): Int = (size - part.size downTo 0).firstOrNull { matches(part, it) } ?: -1
}
