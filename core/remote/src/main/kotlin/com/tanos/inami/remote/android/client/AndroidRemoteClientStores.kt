@file:Suppress("DEPRECATION")

package com.tanos.inami.remote.android.client

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.tanos.inami.remote.cache.InamiRemoteCacheDatabase
import com.tanos.inami.remote.transport.RemoteSecretBox

/**
 * Pairing tokens for other devices, encrypted with a key in the Android Keystore like the app's other
 * secrets. Without secure storage nothing is saved and pairing has to be repeated.
 */
internal class EncryptedRemoteSecretBox(context: Context) : RemoteSecretBox {
    private val preferences: SharedPreferences? = runCatching {
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, FILE_NAME, key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrNull()

    override fun get(key: String): String? = preferences?.getString(key, null)

    override fun put(key: String, value: String) {
        val store = checkNotNull(preferences) { "Secure storage isn't available" }
        check(store.edit().putString(key, value).commit()) { "The pairing couldn't be saved" }
    }

    override fun remove(key: String) {
        preferences?.edit()?.remove(key)?.commit()
    }

    private companion object {
        const val FILE_NAME = "inami_remote_credentials"
    }
}

/** The Remote cache of other devices' libraries, separate from this phone's own library database. */
internal fun createAndroidRemoteCacheDatabase(context: Context): InamiRemoteCacheDatabase =
    Room.databaseBuilder<InamiRemoteCacheDatabase>(context, context.getDatabasePath(InamiRemoteCacheDatabase.NAME).absolutePath)
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()
