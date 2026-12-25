@file:Suppress("DEPRECATION")

package com.tanos.inami.provider.spotify.data

import java.io.File
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.tanos.inami.model.YouTubeMusicLibrary
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
internal data class SavedLibrary(
    val library: YouTubeMusicLibrary,
    val savedAtMs: Long,
    /** The revision each playlist had when its songs were counted. */
    val countedRevisions: Map<String, String> = emptyMap(),
)

internal interface SpotifyAccountStore {
    var session: String?
    var username: String?
    var library: SavedLibrary?
    var webPlayer: SpotifyWebPlayer?

    fun clearAccount()
}

@Singleton
internal class EncryptedSpotifyAccountStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SpotifyAccountStore {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var opened = false

    // Keystore keys never leave the device, so a file restored from elsewhere can't be read; that costs a new login.
    private val preferences: SharedPreferences by lazy {
        try {
            open()
        } catch (_: GeneralSecurityException) {
            reset()
        } catch (_: IOException) {
            reset()
        }.also { opened = true }
    }

    /** Opening the file costs a Keystore call, which people without a Spotify login shouldn't pay at every start. */
    private fun saved(key: String): String? =
        if (opened || File(context.dataDir, "shared_prefs/$NAME.xml").exists()) preferences.getString(key, null) else null

    override var session: String?
        get() = saved(SESSION)
        set(value) = preferences.edit { putString(SESSION, value) }

    override var username: String?
        get() = saved(USERNAME)
        set(value) = preferences.edit { putString(USERNAME, value) }

    override var library: SavedLibrary?
        get() = read(LIBRARY, SavedLibrary.serializer())
        set(value) = write(LIBRARY, SavedLibrary.serializer(), value)

    override var webPlayer: SpotifyWebPlayer?
        get() = read(WEB_PLAYER, SpotifyWebPlayer.serializer())
        set(value) = write(WEB_PLAYER, SpotifyWebPlayer.serializer(), value)

    override fun clearAccount() = preferences.edit {
        remove(SESSION)
        remove(USERNAME)
        remove(LIBRARY)
    }

    private fun <T> read(key: String, serializer: KSerializer<T>): T? =
        saved(key)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }

    private fun <T> write(key: String, serializer: KSerializer<T>, value: T?) = preferences.edit {
        putString(key, value?.let { json.encodeToString(serializer, it) })
    }

    private fun reset(): SharedPreferences {
        context.deleteSharedPreferences(NAME)
        return open()
    }

    private fun open(): SharedPreferences = EncryptedSharedPreferences.create(
        context,
        NAME,
        MasterKey.Builder(context, MasterKey.DEFAULT_MASTER_KEY_ALIAS).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private companion object {
        /** Named in the app's backup rules. */
        const val NAME = "spotify_account"
        const val SESSION = "session"
        const val USERNAME = "username"
        const val LIBRARY = "library"
        const val WEB_PLAYER = "web_player"
    }
}
