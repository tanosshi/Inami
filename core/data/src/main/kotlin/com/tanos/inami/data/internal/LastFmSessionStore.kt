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

    private val securePrefs = runCatching {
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
    }.getOrElse { error ->
        LastFmDebugLog.e(
            stage = "storage/init",
            message = "Encrypted credential storage is unavailable; Last.fm login is disabled",
            error = error,
        )
        null
    }
    private val queuePrefs = context.getSharedPreferences(QUEUE_PREFS_NAME, Context.MODE_PRIVATE)
    private val legacyPrefs = context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
    private val encrypted = securePrefs != null

    private val _profile = MutableStateFlow(readProfile())
    val profile: StateFlow<LastFmProfile?> = _profile.asStateFlow()

    init {
        val migratedQueue = queuePrefs.getString(KEY_QUEUE, null)
            ?: securePrefs?.getString(KEY_QUEUE, null)
            ?: legacyPrefs.getString(KEY_QUEUE, null)
        if (!migratedQueue.isNullOrBlank()) {
            queuePrefs.edit { putString(KEY_QUEUE, migratedQueue) }
        }
        securePrefs?.edit { remove(KEY_QUEUE) }
        legacyPrefs.edit { clear() }
        LastFmDebugLog.i(
            stage = "storage/init",
            message = "Session store ready: encrypted=$encrypted, existingProfile=${_profile.value != null}",
        )
    }

    fun save(profile: LastFmProfile): Boolean {
        val prefs = securePrefs ?: return false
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
            val secureCleared = securePrefs?.edit()
                ?.remove(KEY_USERNAME)
                ?.remove(KEY_SESSION)
                ?.remove(KEY_AVATAR)
                ?.commit()
                ?: true
            legacyPrefs.edit { clear() }
            secureCleared
        }.onFailure {
            LastFmDebugLog.e("storage/clear", "Session clear threw", it)
        }.getOrDefault(false)
        _profile.value = null
        LastFmDebugLog.i("storage/clear", "Session cleared from memory; diskCommit=$cleared")
    }

    private fun readProfile(): LastFmProfile? {
        val prefs = securePrefs ?: return null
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
        queuePrefs.edit { remove(KEY_QUEUE) }
        LastFmDebugLog.d("storage/scrobbles", "Cleared pending scrobble queue")
    }

    private fun readQueue(): List<ScrobbleDto> {
        val raw = queuePrefs.getString(KEY_QUEUE, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ScrobbleDto>>(raw) }
            .onFailure { LastFmDebugLog.w("storage/scrobbles", "Pending queue JSON was invalid", it) }
            .getOrDefault(emptyList())
    }

    private fun writeQueue(queue: List<ScrobbleDto>) {
        queuePrefs.edit { putString(KEY_QUEUE, json.encodeToString<List<ScrobbleDto>>(queue)) }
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
        const val QUEUE_PREFS_NAME = "lastfm_non_secret"
        const val FALLBACK_PREFS_NAME = "lastfm_fallback"
        const val KEY_USERNAME = "username"
        const val KEY_SESSION = "session_key"
        const val KEY_AVATAR = "avatar_url"
        const val KEY_QUEUE = "pending_scrobbles"
    }
}
