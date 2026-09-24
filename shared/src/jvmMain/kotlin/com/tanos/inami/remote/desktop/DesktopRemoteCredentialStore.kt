package com.tanos.inami.remote.desktop

import com.tanos.inami.data.WindowsCredentialStore
import com.tanos.inami.remote.transport.RemoteCredential
import com.tanos.inami.remote.transport.RemoteCredentialStore
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Remote pairing tokens in the DPAPI-protected Windows credential store (FOCUS §64). Keys are a hash
 * of the device ID, so they fit the preferences key limit and reveal nothing about the host. Tokens
 * never touch the device registry file, the Remote cache or logs.
 */
class DesktopRemoteCredentialStore(private val store: WindowsCredentialStore) : RemoteCredentialStore {
    override suspend fun load(deviceId: String): RemoteCredential? = withContext(Dispatchers.IO) {
        store.get(key(deviceId))?.takeIf { it.isNotBlank() }?.let { RemoteCredential(deviceId, it) }
    }

    override suspend fun save(credential: RemoteCredential) = withContext(Dispatchers.IO) {
        store.put(key(credential.deviceId), credential.token)
    }

    override suspend fun delete(deviceId: String) = withContext(Dispatchers.IO) {
        store.remove(key(deviceId))
    }

    private fun key(deviceId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(deviceId.encodeToByteArray())
        return KEY_PREFIX + digest.joinToString("") { byte -> (byte.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    private companion object {
        /** Prefix plus 64 hex characters stays below the 80-character preferences key limit. */
        const val KEY_PREFIX = "remote.token."
    }
}
