@file:Suppress("DEPRECATION")

package com.tanos.inami.provider.soulseek.data.internal

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlin.concurrent.thread

internal class SoulseekCredentialStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences? by lazy { open() }

    @Volatile
    private var loaded = false

    @Volatile
    private var inMemoryCredentials: Credentials? = null

    init {
        thread(name = "soulseek-credentials", isDaemon = true) { load() }
    }

    fun save(username: String, password: String) = synchronized(this) {
        inMemoryCredentials = Credentials(username, password)
        loaded = true
        prefs?.edit {
            putString(KEY_USERNAME, username)
            putString(KEY_PASSWORD, password)
        }
    }

    fun get(): Credentials? {
        if (!loaded) load()
        return inMemoryCredentials?.takeIf { credentials ->
            credentials.username.isNotBlank() && credentials.password.isNotEmpty()
        }
    }

    fun clear() = synchronized(this) {
        inMemoryCredentials = null
        loaded = true
        prefs?.edit {
            remove(KEY_USERNAME)
            remove(KEY_PASSWORD)
        }
    }

    private fun load() = synchronized(this) {
        if (loaded) return@synchronized
        val store = prefs
        val username = store?.getString(KEY_USERNAME, null)
        val password = store?.getString(KEY_PASSWORD, null)
        inMemoryCredentials = if (username != null && password != null) Credentials(username, password) else null
        loaded = true
    }

    private fun open(): SharedPreferences? = runCatching {
        val masterKey = MasterKey.Builder(appContext, MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            "soulseek_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrNull()

    data class Credentials(val username: String, val password: String)

    private companion object {
        const val KEY_USERNAME = "username"
        const val KEY_PASSWORD = "password"
    }
}
