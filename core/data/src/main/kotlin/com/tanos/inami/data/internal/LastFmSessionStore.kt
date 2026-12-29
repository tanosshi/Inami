@file:Suppress("DEPRECATION")

package com.tanos.inami.data.internal

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.tanos.inami.model.LastFmProfile
import com.tanos.inami.model.Scrobble
import com.tanos.inami.network.lastfm.LastFmDebugLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Opens its files on first use. The player's dependencies include this store, and opening encrypted storage
 * waits on the Android Keystore, which would hold up the first screen.
 */
internal class LastFmSessionStore(private val context: Context) {

    private class Files(val secure: SharedPreferences?, val queue: SharedPreferences, val legacy: SharedPreferences)

    private val files by lazy {
        Files(
            secure = openSecurePrefs(),
            queue = context.getSharedPreferences(QUEUE_PREFS_NAME, Context.MODE_PRIVATE),
            legacy = context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE),
        ).also(::migrateQueue)
    }
    private val securePrefs get() = files.secure
    private val queuePrefs get() = files.queue
    private val legacyPrefs get() = files.legacy
    private val encrypted get() = securePrefs != null
    private val queueLock = Any()

    private val _profile by lazy { MutableStateFlow(readProfile()) }
    val profile: StateFlow<LastFmProfile?> get() = _profile

    private fun openSecurePrefs(): SharedPreferences? = runCatching {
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

    private fun migrateQueue(files: Files) {
        val migratedQueue = files.queue.getString(KEY_QUEUE, null)
            ?: files.secure?.getString(KEY_QUEUE, null)
            ?: files.legacy.getString(KEY_QUEUE, null)
        if (!migratedQueue.isNullOrBlank()) {
            files.queue.edit { putString(KEY_QUEUE, migratedQueue) }
        }
        files.secure?.edit { remove(KEY_QUEUE) }
        files.legacy.edit { clear() }
        LastFmDebugLog.i(
            stage = "storage/init",
            message = "Session store ready: encrypted=${files.secure != null}",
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

    /**
     * Adds [scrobble] for [username] unless it is already queued, dropping entries Last.fm would refuse as too old
     * and the oldest ones beyond [MAX_PENDING]. Returns how many are queued for [username].
     */
    fun queuePending(scrobble: Scrobble, username: String, oldestAcceptedSec: Long): Int = synchronized(queueLock) {
        val dto = scrobble.toDto(username)
        val queue = readQueue().filter { it.timestampSec >= oldestAcceptedSec }.toMutableList()
        if (queue.none { it.key == dto.key }) queue += dto
        val kept = queue.takeLast(MAX_PENDING)
        writeQueue(kept)
        LastFmDebugLog.d(
            stage = "storage/scrobbles",
            message = "Queued pending scrobble artist=${scrobble.artist.take(80)} track=${scrobble.track.take(80)} total=${kept.size}",
        )
        kept.count { it.belongsTo(username) }
    }

    /** Queued scrobbles [username] may send; entries from before accounts were recorded belong to whoever is signed in. */
    fun pendingFor(username: String?): List<PendingScrobble> {
        if (username == null) return emptyList()
        return synchronized(queueLock) { readQueue() }
            .filter { it.belongsTo(username) }
            .map { PendingScrobble(it.key, it.toModel()) }
    }

    /** Removes only the given entries, so scrobbles queued while a flush was sending are never lost. */
    fun removePending(keys: Collection<String>) {
        if (keys.isEmpty()) return
        synchronized(queueLock) {
            val drop = keys.toHashSet()
            writeQueue(readQueue().filterNot { it.key in drop })
        }
    }

    private fun readQueue(): List<ScrobbleDto> {
        val raw = queuePrefs.getString(KEY_QUEUE, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ScrobbleDto>>(raw) }
            .onFailure { LastFmDebugLog.w("storage/scrobbles", "Pending queue JSON was invalid", it) }
            .getOrDefault(emptyList())
    }

    private fun writeQueue(queue: List<ScrobbleDto>) {
        queuePrefs.edit { if (queue.isEmpty()) remove(KEY_QUEUE) else putString(KEY_QUEUE, json.encodeToString<List<ScrobbleDto>>(queue)) }
    }

    @Serializable
    private data class ScrobbleDto(
        val artist: String,
        val track: String,
        val album: String? = null,
        val timestampSec: Long,
        val durationSec: Int? = null,
        val username: String? = null,
    ) {
        val key: String get() = "$timestampSec|${artist.lowercase()}|${track.lowercase()}"

        fun belongsTo(account: String): Boolean = username == null || username.equals(account, ignoreCase = true)

        fun toModel() = Scrobble(artist, track, album, timestampSec, durationSec)
    }

    private fun Scrobble.toDto(username: String) = ScrobbleDto(artist, track, album, timestampSec, durationSec, username)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val SECURE_PREFS_NAME = "lastfm_secure"
        const val QUEUE_PREFS_NAME = "lastfm_non_secret"
        const val FALLBACK_PREFS_NAME = "lastfm_fallback"
        const val KEY_USERNAME = "username"
        const val KEY_SESSION = "session_key"
        const val KEY_AVATAR = "avatar_url"
        const val KEY_QUEUE = "pending_scrobbles"
        const val MAX_PENDING = 3_000
    }
}

internal data class PendingScrobble(val key: String, val scrobble: Scrobble)
