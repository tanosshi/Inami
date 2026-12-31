@file:Suppress("DEPRECATION")

package com.tanos.inami.provider.soulseek.data.internal

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.concurrent.thread

internal class SoulseekCredentialStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences? by lazy { open() }

    @Volatile
    private var loaded = false

    @Volatile
    private var inMemoryCredentials: Credentials? = null

    private val accountFlow = MutableStateFlow<Account?>(null)

    /** Null until the store has been read. */
    val account: StateFlow<Account?> = accountFlow.asStateFlow()

    private val saveCount = MutableStateFlow(0)

    /** Goes up with every login that is saved, also when only the password is another one. */
    val saves: StateFlow<Int> = saveCount.asStateFlow()

    init {
        thread(name = "soulseek-credentials", isDaemon = true) { load() }
    }

    fun save(username: String, password: String) = synchronized(this) {
        inMemoryCredentials = Credentials(username, password)
        loaded = true
        saveCount.value++
        prefs?.edit {
            putString(KEY_USERNAME, username)
            putString(KEY_PASSWORD, password)
        }
        publish()
    }

    fun get(): Credentials? {
        if (!loaded) load()
        return inMemoryCredentials?.takeIf(Credentials::isComplete)
    }

    fun clear() = synchronized(this) {
        inMemoryCredentials = null
        loaded = true
        prefs?.edit {
            remove(KEY_USERNAME)
            remove(KEY_PASSWORD)
        }
        publish()
    }

    private fun load() = synchronized(this) {
        if (loaded) return@synchronized
        val store = prefs
        val username = store?.getString(KEY_USERNAME, null)
        val password = store?.getString(KEY_PASSWORD, null)
        inMemoryCredentials = if (username != null && password != null) Credentials(username, password) else null
        loaded = true
        publish()
    }

    private fun publish() {
        accountFlow.value = Account(inMemoryCredentials?.takeIf(Credentials::isComplete)?.username)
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

    data class Credentials(val username: String, val password: String) {
        val isComplete: Boolean get() = username.isNotBlank() && password.isNotEmpty()
    }

    /** [username] is null while signed out. */
    data class Account(val username: String?)

    private companion object {
        const val KEY_USERNAME = "username"
        const val KEY_PASSWORD = "password"
    }
}
