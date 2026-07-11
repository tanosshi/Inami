@file:Suppress("DEPRECATION")

package com.tanos.inami.data.internal

import android.content.Context
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.tanos.inami.model.LastFmProfile
import com.tanos.inami.model.Scrobble
import com.tanos.inami.network.lastfm.LastFmDebugLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal class LastFmSessionStore(context: Context) {

    private val securePrefsAttempt = runCatching {
        val masterKey = MasterKey.Builder(context, MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            SECURE_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val encrypted = securePrefsAttempt.isSuccess
    private val prefs = securePrefsAttempt.getOrElse { error ->
        LastFmDebugLog.w(
            stage = "storage/init",
            message = "EncryptedSharedPreferences failed; using private SharedPreferences fallback so login still works",
            error = error,
        )
        context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _profile = MutableStateFlow(readProfile())
    val profile: StateFlow<LastFmProfile?> = _profile.asStateFlow()

    init {
        LastFmDebugLog.i(
            stage = "storage/init",
            message = "Session store ready: encrypted=$encrypted, existingProfile=${_profile.value != null}",
        )
    }

    fun save(profile: LastFmProfile): Boolean {
        LastFmDebugLog.d(
            stage = "storage/save",
            message = "Saving profile username=${profile.username}, sessionKey=${LastFmDebugLog.redacted(profile.sessionKey)}, " +
                "encrypted=$encrypted",
        )
        val saved = runCatching {
            prefs.edit()
                .putString(KEY_USERNAME, profile.username)
                .putString(KEY_SESSION, profile.sessionKey)
                .putString(KEY_AVATAR, profile.avatarUrl)
                .commit()
        }.onFailure {
            LastFmDebugLog.e("storage/save", "SharedPreferences write threw", it)
        }.getOrDefault(false)

        if (saved) {
            _profile.value = profile
            LastFmDebugLog.i("storage/save", "Profile saved successfully")
        } else {
            LastFmDebugLog.e("storage/save", "Profile save returned false")
        }
        return saved
    }

    fun clear() {
        LastFmDebugLog.d("storage/clear", "Clearing stored Last.fm session")
        val cleared = runCatching {
            prefs.edit()
                .remove(KEY_USERNAME)
                .remove(KEY_SESSION)
                .remove(KEY_AVATAR)
                .commit()
        }.onFailure {
            LastFmDebugLog.e("storage/clear", "Session clear threw", it)
        }.getOrDefault(false)
        _profile.value = null
        LastFmDebugLog.i("storage/clear", "Session cleared from memory; diskCommit=$cleared")
    }

    private fun readProfile(): LastFmProfile? {
        return runCatching {
            val username = prefs.getString(KEY_USERNAME, null)?.takeIf(String::isNotBlank) ?: return null
            val session = prefs.getString(KEY_SESSION, null)?.takeIf(String::isNotBlank) ?: return null
            LastFmProfile(
                username = username,
                sessionKey = session,
                avatarUrl = prefs.getString(KEY_AVATAR, null),
            )
        }.onSuccess { profile ->
            LastFmDebugLog.d(
                stage = "storage/read",
                message = "Stored profile read: present=${profile != null}, username=${profile?.username.orEmpty()}, encrypted=$encrypted",
            )
        }.onFailure {
            LastFmDebugLog.e("storage/read", "Stored profile could not be read", it)
        }.getOrNull()
    }

    fun queuePending(scrobble: Scrobble) {
        val queue = readQueue().toMutableList()
        queue += scrobble.toDto()
        writeQueue(queue)
        LastFmDebugLog.d(
            stage = "storage/scrobbles",
            message = "Queued pending scrobble artist=${scrobble.artist.take(80)} track=${scrobble.track.take(80)} total=${queue.size}",
        )
    }

    fun pending(): List<Scrobble> = readQueue().map { it.toModel() }

    fun clearPending() {
        prefs.edit { remove(KEY_QUEUE) }
        LastFmDebugLog.d("storage/scrobbles", "Cleared pending scrobble queue")
    }

    private fun readQueue(): List<ScrobbleDto> {
        val raw = prefs.getString(KEY_QUEUE, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ScrobbleDto>>(raw) }
            .onFailure { LastFmDebugLog.w("storage/scrobbles", "Pending queue JSON was invalid", it) }
            .getOrDefault(emptyList())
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
        const val SECURE_PREFS_NAME = "lastfm_secure"
        const val FALLBACK_PREFS_NAME = "lastfm_fallback"
        const val KEY_USERNAME = "username"
        const val KEY_SESSION = "session_key"
        const val KEY_AVATAR = "avatar_url"
        const val KEY_QUEUE = "pending_scrobbles"
    }
}
