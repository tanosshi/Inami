package com.tanos.inami.data.internal

import com.tanos.inami.data.LoginTransferRepository
import com.tanos.inami.data.WrongPassphraseException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal object LoginBundleCipher {
    const val FORMAT = "inami-logins"
    private const val VERSION = 2
    private const val ITERATIONS = 310_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()

    fun isEncrypted(text: String): Boolean = envelopeOrNull(text) != null

    fun encrypt(plain: String, passphrase: CharArray, iterations: Int = ITERATIONS): String {
        require(passphrase.size >= LoginTransferRepository.MIN_PASSPHRASE_LENGTH) { "Passphrase is too short" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(FORMAT.encodeToByteArray())
        val sealed = cipher.doFinal(plain.encodeToByteArray())
        val envelope = Envelope(FORMAT, VERSION, iterations, salt.b64(), iv.b64(), sealed.b64())
        return json.encodeToString(Envelope.serializer(), envelope)
    }

    fun decrypt(text: String, passphrase: CharArray): String {
        val envelope = envelopeOrNull(text) ?: throw IllegalArgumentException("Not an encrypted login file")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            key(passphrase, envelope.salt.unb64(), envelope.iterations),
            GCMParameterSpec(TAG_BITS, envelope.iv.unb64()),
        )
        cipher.updateAAD(FORMAT.encodeToByteArray())
        return try {
            cipher.doFinal(envelope.data.unb64()).decodeToString()
        } catch (_: AEADBadTagException) {
            throw WrongPassphraseException()
        }
    }

    private fun key(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        try {
            val encoded = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(encoded, "AES")
        } finally {
            spec.clearPassword()
        }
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
