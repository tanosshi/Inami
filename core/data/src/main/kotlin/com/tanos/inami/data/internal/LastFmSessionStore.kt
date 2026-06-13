@file:Suppress("DEPRECATION")

package com.tanos.inami.data.internal

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.tanos.inami.model.LastFmProfile
import com.tanos.inami.model.Scrobble
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal class LastFmSessionStore(context: Context) {

    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context, MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "lastfm_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse {
        // TODO: keystore unavailable (rooted/odd OEM) — degrade gracefully without ever
        context.getSharedPreferences("lastfm_fallback", Context.MODE_PRIVATE)
    }

    private val encrypted = prefs.javaClass.simpleName.contains("Encrypted", ignoreCase = true)

    private val _profile = MutableStateFlow(readProfile())
    val profile: StateFlow<LastFmProfile?> = _profile.asStateFlow()

    fun save(profile: LastFmProfile) {
        if (!encrypted) return // never persist the key without encryption
        prefs.edit {
            putString(KEY_USERNAME, profile.username)
            putString(KEY_SESSION, profile.sessionKey)
            putString(KEY_AVATAR, profile.avatarUrl)
        }
        _profile.value = profile
    }

    fun clear() {
        prefs.edit {
            remove(KEY_USERNAME)
            remove(KEY_SESSION)
            remove(KEY_AVATAR)
        }
        _profile.value = null
    }

    private fun readProfile(): LastFmProfile? {
        val username = prefs.getString(KEY_USERNAME, null) ?: return null
        val session = prefs.getString(KEY_SESSION, null) ?: return null
        return LastFmProfile(username = username, sessionKey = session, avatarUrl = prefs.getString(KEY_AVATAR, null))
    }


    fun queuePending(scrobble: Scrobble) {
        val queue = readQueue().toMutableList()
        queue += scrobble.toDto()
        writeQueue(queue)
    }

    fun pending(): List<Scrobble> = readQueue().map { it.toModel() }

    fun clearPending() {
        prefs.edit { remove(KEY_QUEUE) }
    }

    private fun readQueue(): List<ScrobbleDto> {
        val raw = prefs.getString(KEY_QUEUE, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ScrobbleDto>>(raw) }.getOrDefault(emptyList())
    }

    private fun writeQueue(queue: List<ScrobbleDto>) {
        prefs.edit { putString(KEY_QUEUE, json.encodeToString<List<ScrobbleDto>>(queue)) }
    }

    @Serializable
    private data class ScrobbleDto(
        val artist: String,
        val track: String,
        val album: String? = null,
        val timestampSec: Long,
        val durationSec: Int? = null,
    ) {
        fun toModel() = Scrobble(artist, track, album, timestampSec, durationSec)
    }

    private fun Scrobble.toDto() = ScrobbleDto(artist, track, album, timestampSec, durationSec)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val KEY_USERNAME = "username"
        const val KEY_SESSION = "session_key"
        const val KEY_AVATAR = "avatar_url"
        const val KEY_QUEUE = "pending_scrobbles"
    }
}
