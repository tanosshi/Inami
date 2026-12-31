package com.tanos.inami.network.lastfm

import android.content.Context
import android.content.SharedPreferences
import com.tanos.inami.model.LastFmKeySlot
import com.tanos.inami.network.security.EncryptedStorage

/** Last.fm only wants the secret for signing in and for what needs the account, so [sharedSecret] may be empty. */
data class LastFmCredentials(val apiKey: String, val sharedSecret: String) {
    val canSign: Boolean get() = sharedSecret.isNotBlank()
}

data class LastFmStoredKeys(
    val own: LastFmCredentials? = null,
    val added: LastFmCredentials? = null,
    val signIn: LastFmKeySlot = LastFmKeySlot.MAIN,
)

class LastFmKeyStore(private val context: Context) {

    private val prefs: SharedPreferences? by lazy {
        runCatching {
            EncryptedStorage.open(context, PREFS)
        }.onFailure { LastFmDebugLog.e("keys/init", "Encrypted key storage is unavailable", it) }.getOrNull()
    }

    fun read(): LastFmStoredKeys = runCatching {
        val store = prefs ?: return LastFmStoredKeys()
        LastFmStoredKeys(
            own = store.credentials(KEY_API, KEY_SECRET)?.takeIf { it.canSign },
            added = store.credentials(KEY_ADDED_API, KEY_ADDED_SECRET),
            signIn = if (store.getBoolean(KEY_SIGN_IN_ADDED, false)) LastFmKeySlot.ADDED else LastFmKeySlot.MAIN,
        )
    }.getOrDefault(LastFmStoredKeys())

    fun save(keys: LastFmStoredKeys): Boolean = runCatching {
        prefs?.edit()
            ?.put(KEY_API, KEY_SECRET, keys.own)
            ?.put(KEY_ADDED_API, KEY_ADDED_SECRET, keys.added)
            ?.putBoolean(KEY_SIGN_IN_ADDED, keys.signIn == LastFmKeySlot.ADDED)
            ?.commit() == true
    }.getOrDefault(false)

    private fun SharedPreferences.credentials(keyName: String, secretName: String): LastFmCredentials? {
        val key = getString(keyName, null)?.takeIf(String::isNotBlank) ?: return null
        return LastFmCredentials(key, getString(secretName, null).orEmpty())
    }

    private fun SharedPreferences.Editor.put(keyName: String, secretName: String, credentials: LastFmCredentials?) =
        if (credentials == null) {
            remove(keyName).remove(secretName)
        } else {
            putString(keyName, credentials.apiKey).putString(secretName, credentials.sharedSecret)
        }

    private companion object {
        const val PREFS = "lastfm_own_key"
        const val KEY_API = "api_key"
        const val KEY_SECRET = "shared_secret"
        const val KEY_ADDED_API = "added_api_key"
        const val KEY_ADDED_SECRET = "added_shared_secret"
        const val KEY_SIGN_IN_ADDED = "sign_in_with_added"
    }
}
