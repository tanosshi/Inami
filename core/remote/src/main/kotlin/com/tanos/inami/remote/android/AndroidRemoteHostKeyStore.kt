package com.tanos.inami.remote.android

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.tanos.inami.remote.auth.RemoteHostKey
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.ECGenParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** The host identity key lives in the Android Keystore and never leaves it. Call off the main thread. */
@Singleton
class AndroidRemoteHostKeyStore @Inject constructor() {
    @Volatile private var cached: RemoteHostKey? = null

    @Synchronized fun key(): RemoteHostKey {
        cached?.let { return it }
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        val existing = (store.getKey(ALIAS, null) as? PrivateKey)?.let { private ->
            store.getCertificate(ALIAS)?.publicKey?.let { KeyPair(it, private) }
        }
        val keys = existing ?: KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).run {
            initialize(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build())
            generateKeyPair()
        }
        return RemoteHostKey.fromKeyPair(keys).also { cached = it }
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "inami_remote_host_identity"
    }
}
