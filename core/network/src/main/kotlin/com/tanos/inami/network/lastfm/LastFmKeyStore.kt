@file:Suppress("DEPRECATION")

package com.tanos.inami.network.lastfm

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class LastFmCredentials(val apiKey: String, val sharedSecret: String)

class LastFmKeyStore(private val context: Context) {

    private val prefs: SharedPreferences? by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context, MasterKey.DEFAULT_MASTER_KEY_ALIAS)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }.onFailure { LastFmDebugLog.e("keys/init", "Encrypted key storage is unavailable", it) }.getOrNull()
    }

    fun read(): LastFmCredentials? = runCatching {
        val store = prefs ?: return null
        val key = store.getString(KEY_API, null)?.takeIf(String::isNotBlank) ?: return null
        val secret = store.getString(KEY_SECRET, null)?.takeIf(String::isNotBlank) ?: return null
        LastFmCredentials(key, secret)
    }.getOrNull()

    fun save(credentials: LastFmCredentials): Boolean = runCatching {
        prefs?.edit()
            ?.putString(KEY_API, credentials.apiKey)
            ?.putString(KEY_SECRET, credentials.sharedSecret)
            ?.commit() == true
    }.getOrDefault(false)

    fun clear(): Boolean = runCatching { prefs?.edit()?.clear()?.commit() ?: true }.getOrDefault(false)

    private companion object {
        const val PREFS = "lastfm_own_key"
        const val KEY_API = "api_key"
        const val KEY_SECRET = "shared_secret"
    }
}
