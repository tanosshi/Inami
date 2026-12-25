package com.tanos.inami.data.onlinecopy

import com.tanos.inami.data.internal.PassphraseCipher
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Mark, iterations, salt, iv, then the zipped backup sealed with the password. */
internal object OnlineCopyFormat {
    private val mark = "INAMICOPY1".encodeToByteArray()
    private val headerBytes = mark.size + Int.SIZE_BYTES + PassphraseCipher.SALT_BYTES + PassphraseCipher.IV_BYTES

    // The number comes from a file off the internet, so it must not be able to keep the phone busy for minutes.
    private val iterationRange = 1..2_000_000

    fun lock(backup: String, password: CharArray, iterations: Int = PassphraseCipher.ITERATIONS): ByteArray {
        val zipped = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(backup.encodeToByteArray()) }
        }.toByteArray()
        val sealed = PassphraseCipher.seal(zipped, password, mark, iterations)
        return ByteBuffer.allocate(headerBytes + sealed.data.size)
            .put(mark).putInt(sealed.iterations).put(sealed.salt).put(sealed.iv).put(sealed.data)
            .array()
    }

    /** Null when [bytes] is something else than a locked backup. */
    fun unlock(bytes: ByteArray, password: CharArray): String? {
        if (bytes.size <= headerBytes || !bytes.copyOf(mark.size).contentEquals(mark)) return null
        val buffer = ByteBuffer.wrap(bytes, mark.size, bytes.size - mark.size)
        val iterations = buffer.getInt()
        if (iterations !in iterationRange) return null
        fun next(size: Int) = ByteArray(size).also { buffer.get(it) }
        val sealed = PassphraseCipher.Sealed(
            iterations, next(PassphraseCipher.SALT_BYTES), next(PassphraseCipher.IV_BYTES), next(buffer.remaining()),
        )
        val zipped = PassphraseCipher.open(sealed, password, mark)
        return GZIPInputStream(zipped.inputStream()).use { it.readBytes() }.decodeToString()
    }
}
