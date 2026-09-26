package com.tanos.inami.remote.transport

import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Secret storage the platform protects, such as EncryptedSharedPreferences on Android. */
interface RemoteSecretBox {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
}

/**
 * Pairing tokens kept in a [RemoteSecretBox] (FOCUS §64). Entries are keyed by a hash of the device ID, so the
 * box never names a device, and tokens never leave it except to the transport.
 */
class SecretBoxRemoteCredentialStore(private val box: RemoteSecretBox) : RemoteCredentialStore {
    override suspend fun load(deviceId: String): RemoteCredential? = withContext(Dispatchers.IO) {
        box.get(key(deviceId))?.takeIf { it.isNotBlank() }?.let { RemoteCredential(deviceId, it) }
    }

    override suspend fun save(credential: RemoteCredential) = withContext(Dispatchers.IO) {
        box.put(key(credential.deviceId), credential.token)
    }

    override suspend fun delete(deviceId: String) = withContext(Dispatchers.IO) {
        box.remove(key(deviceId))
    }

    private fun key(deviceId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(deviceId.encodeToByteArray())
        return KEY_PREFIX + digest.joinToString("") { byte -> (byte.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    private companion object {
        const val KEY_PREFIX = "remote.token."
    }
}
