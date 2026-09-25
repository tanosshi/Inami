package com.tanos.inami.remote.auth

import com.tanos.inami.remote.protocol.RemoteIdentityProof
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * A host's long-lived identity key. Clients pin [publicKey] at pairing and later require a signature
 * over a fresh challenge before presenting their token, so another device at a known address, or one
 * advertising a paired device ID, never receives it. P-256 is used because every supported Android
 * version and the desktop JVM provide it.
 */
class RemoteHostKey private constructor(private val keys: KeyPair) {
    val publicKey: String = encode(keys.public.encoded)

    /**
     * PKCS#8 private and X.509 public key bytes for private host storage; null for a platform key that
     * cannot be exported. Never log or send these.
     */
    fun export(): Pair<ByteArray, ByteArray>? = keys.private.encoded?.let { it to keys.public.encoded }

    fun prove(challenge: String, deviceId: String, protocolVersion: Int): RemoteIdentityProof {
        val signer = Signature.getInstance(ALGORITHM)
        signer.initSign(keys.private)
        signer.update(signedBytes(challenge, deviceId, publicKey))
        return RemoteIdentityProof(deviceId, protocolVersion, publicKey, encode(signer.sign()))
    }

    override fun toString() = "RemoteHostKey"

    companion object {
        private const val ALGORITHM = "SHA256withECDSA"
        private const val CHALLENGE_BYTES = 32

        fun generate(random: SecureRandom = SecureRandom()): RemoteHostKey {
            val generator = KeyPairGenerator.getInstance("EC")
            generator.initialize(ECGenParameterSpec("secp256r1"), random)
            return RemoteHostKey(generator.generateKeyPair())
        }

        /** Wraps platform-held keys, such as a non-exportable Android Keystore key. */
        fun fromKeyPair(keys: KeyPair): RemoteHostKey = RemoteHostKey(keys)

        fun restore(privateKey: ByteArray, publicKey: ByteArray): RemoteHostKey {
            val factory = KeyFactory.getInstance("EC")
            return RemoteHostKey(KeyPair(factory.generatePublic(X509EncodedKeySpec(publicKey)),
                factory.generatePrivate(PKCS8EncodedKeySpec(privateKey))))
        }

        fun newChallenge(random: SecureRandom = SecureRandom()): String =
            encode(ByteArray(CHALLENGE_BYTES).also(random::nextBytes))

        fun isChallenge(value: String): Boolean =
            value.length == 43 && value.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }

        /** True only when [proof] is a valid signature over [challenge] for [deviceId] by the proof's own key. */
        fun verify(proof: RemoteIdentityProof, challenge: String, deviceId: String): Boolean = try {
            proof.deviceId == deviceId && proof.identityKey.length <= 512 && proof.signature.length <= 512 &&
                Signature.getInstance(ALGORITHM).run {
                    initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decode(proof.identityKey))))
                    update(signedBytes(challenge, deviceId, proof.identityKey))
                    verify(decode(proof.signature))
                }
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }

        private fun signedBytes(challenge: String, deviceId: String, key: String) =
            "inami-remote-identity\n$challenge\n$deviceId\n$key".toByteArray(Charsets.UTF_8)

        private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        private fun decode(value: String) = Base64.getUrlDecoder().decode(value)
    }
}
