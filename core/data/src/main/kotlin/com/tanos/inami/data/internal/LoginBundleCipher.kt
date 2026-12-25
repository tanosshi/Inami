package com.tanos.inami.data.internal

import com.tanos.inami.data.LoginTransferRepository
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal object LoginBundleCipher {
    const val FORMAT = "inami-logins"
    private const val VERSION = 2

    private val json = Json { ignoreUnknownKeys = true }

    fun isEncrypted(text: String): Boolean = envelopeOrNull(text) != null

    fun encrypt(plain: String, passphrase: CharArray, iterations: Int = PassphraseCipher.ITERATIONS): String {
        require(passphrase.size >= LoginTransferRepository.MIN_PASSPHRASE_LENGTH) { "Passphrase is too short" }
        val sealed = PassphraseCipher.seal(plain.encodeToByteArray(), passphrase, FORMAT.encodeToByteArray(), iterations)
        val envelope = Envelope(FORMAT, VERSION, iterations, sealed.salt.b64(), sealed.iv.b64(), sealed.data.b64())
        return json.encodeToString(Envelope.serializer(), envelope)
    }

    fun decrypt(text: String, passphrase: CharArray): String {
        val envelope = envelopeOrNull(text) ?: throw IllegalArgumentException("Not an encrypted login file")
        val sealed = PassphraseCipher.Sealed(
            envelope.iterations, envelope.salt.unb64(), envelope.iv.unb64(), envelope.data.unb64(),
        )
        return PassphraseCipher.open(sealed, passphrase, FORMAT.encodeToByteArray()).decodeToString()
    }

    private fun envelopeOrNull(text: String): Envelope? =
        runCatching { json.decodeFromString(Envelope.serializer(), text) }.getOrNull()?.takeIf { it.format == FORMAT }

    private fun ByteArray.b64(): String = Base64.getEncoder().encodeToString(this)

    private fun String.unb64(): ByteArray = Base64.getDecoder().decode(this)

    @Serializable
    private data class Envelope(
        val format: String,
        val version: Int,
        val iterations: Int,
        val salt: String,
        val iv: String,
        val data: String,
    )
}
