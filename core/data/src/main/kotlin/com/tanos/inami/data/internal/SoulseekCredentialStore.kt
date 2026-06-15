@file:Suppress("DEPRECATION")

package com.tanos.inami.data.internal

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

internal class SoulseekCredentialStore(context: Context) {
    private val prefs: SharedPreferences? = runCatching {
        val masterKey = MasterKey.Builder(context, MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "soulseek_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrNull()

    @Volatile
    private var inMemoryCredentials: Credentials? = read()

    init {
        if (inMemoryCredentials == null) {
            save(SoulseekDefaults.DEFAULT_USERNAME, SoulseekDefaults.DEFAULT_PASSWORD)
        }
    }

    fun save(username: String, password: String) {
        inMemoryCredentials = Credentials(username, password)
        prefs?.edit {
            putString(KEY_USERNAME, username)
            putString(KEY_PASSWORD, password)
        }
    }

    fun get(): Credentials? = inMemoryCredentials

    private fun read(): Credentials? {
        val username = prefs?.getString(KEY_USERNAME, null) ?: return null
        val password = prefs.getString(KEY_PASSWORD, null) ?: return null
        return Credentials(username, password)
    }

    data class Credentials(val username: String, val password: String)

    private companion object {
        const val KEY_USERNAME = "username"
        const val KEY_PASSWORD = "password"
    }
}

internal object SoulseekDefaults {
    const val DEFAULT_USERNAME = "inami_f22bc566"
    const val DEFAULT_PASSWORD = "uIcyhFEDtHAqnAU"
}
