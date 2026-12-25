package com.tanos.inami.data.internal

import com.tanos.inami.data.WrongPassphraseException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM with a key from PBKDF2. */
internal object PassphraseCipher {
    const val ITERATIONS = 310_000
    const val SALT_BYTES = 16
    const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128

    private val random = SecureRandom()

    class Sealed(val iterations: Int, val salt: ByteArray, val iv: ByteArray, val data: ByteArray)

    fun seal(plain: ByteArray, passphrase: CharArray, context: ByteArray, iterations: Int = ITERATIONS): Sealed {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = cipher(Cipher.ENCRYPT_MODE, passphrase, salt, iv, iterations, context)
        return Sealed(iterations, salt, iv, cipher.doFinal(plain))
    }

    fun open(sealed: Sealed, passphrase: CharArray, context: ByteArray): ByteArray = try {
        cipher(Cipher.DECRYPT_MODE, passphrase, sealed.salt, sealed.iv, sealed.iterations, context).doFinal(sealed.data)
    } catch (_: AEADBadTagException) {
        throw WrongPassphraseException()
    }

    private fun cipher(
        mode: Int,
        passphrase: CharArray,
        salt: ByteArray,
        iv: ByteArray,
        iterations: Int,
        context: ByteArray,
    ): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, key(passphrase, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        updateAAD(context)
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
}
