package com.tanos.inami.data

import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import java.security.MessageDigest
import java.time.Instant
import java.util.prefs.Preferences
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

class DesktopHomeStatsRepository(
    private val database: InamiDatabase,
    private val player: PlayerController,
    settings: Flow<AppSettings>,
    preferences: Preferences,
) : HomeStatsRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settingsState = settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())
    private val credentials = WindowsCredentialStore(preferences.node("secure-accounts"))
    private val queuePreferences = preferences.node("lastfm-scrobble-queue")
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient()
    private var session: PlaybackSession? = null

    override val state: StateFlow<HomeStats> = combine(
        database.playStatsDao().recentPlays(null, null, 80),
        database.playStatsDao().topSongs(24),
        database.playStatsDao().topArtists(24),
        database.playStatsDao().genreHistogram(),
    ) { recent, songs, artists, genres ->
        HomeStats(
            recentSongIds = recent.distinctBy { it.songId }.map { it.songId }.take(24),
            topSongIds = songs.map { it.songId },
            artistPlayCounts = artists.associate { it.artistId to it.playCount },
            genrePlayCounts = genres.associate { it.tag.lowercase() to it.playCount },
        )
    }.stateIn(scope, SharingStarted.Eagerly, HomeStats())

    init {
        scope.launch {
            player.state.combine(
                player.positionState.map { it.positionMs / 1000 }.distinctUntilChanged()
            ) { state, posSec -> state to posSec }
                .collect { (playback, positionSec) ->
                    val song = playback.currentSong
                    val active = session
                    if (song == null || active?.song?.id != song.id || active.song.sourceUri != song.sourceUri) {
                        active?.let { finishSession(it) }
                        session = song?.let { PlaybackSession(it, Instant.now().epochSecond) }
                    }
                    val current = session
                    if (current != null) {
                        current.maxPositionMs = maxOf(current.maxPositionMs, positionSec * 1000L)
                        val duration = playback.durationMs.takeIf { it > 0 } ?: current.song.durationMs
                        val threshold = min(duration / 2L, 240_000L)
                        if (!current.completed && duration >= 30_000L && current.maxPositionMs >= threshold) {
                            current.completed = true
                            recordCompleted(current)
                        }
                    }
                }
        }
        scope.launch {
            while (isActive) {
                delay(60_000L)
                retryScrobbles()
            }
        }
    }

    private suspend fun finishSession(value: PlaybackSession) {
        if (value.completed || value.recordedPartial || value.maxPositionMs < 3_000L) return
        value.recordedPartial = true
        if (value.song.source == SongSource.LOCAL && value.song.id > 0L) {
            runCatching {
                database.playStatsDao().record(
                    PlayEventEntity(
                        songId = value.song.id,
                        playedAtSec = value.startedAtSec,
                        msPlayed = value.maxPositionMs,
                        completed = false,
                    ),
                )
            }
        }
    }

    private suspend fun recordCompleted(value: PlaybackSession) {
        val currentSettings = settingsState.value
        if (value.song.source == SongSource.LOCAL && value.song.id > 0L) {
            runCatching {
                database.playStatsDao().record(
                    PlayEventEntity(
                        songId = value.song.id,
                        playedAtSec = value.startedAtSec,
                        msPlayed = value.maxPositionMs,
                        completed = true,
                    ),
                )
            }
        }
        if (currentSettings.telemetryEnabled) {
            database.telemetryDao().increment("playback", "completed_tracks", 1)
            database.telemetryDao().increment("playback", "milliseconds", value.maxPositionMs)
        }
        if (currentSettings.scrobblingEnabled && currentSettings.networking.lastFmTrackingEnabled) {
            submitOrQueue(PendingScrobble(value.song.artist, value.song.title, value.startedAtSec))
        }
    }

    private fun submitOrQueue(item: PendingScrobble) {
        val settings = settingsState.value
        if (settings.networking.offlineMode || runCatching { submitScrobble(item) }.isFailure) {
            saveQueue((loadQueue() + item).distinctBy { "${it.artist}\u0000${it.track}\u0000${it.timestamp}" }.takeLast(MAX_QUEUE))
        }
    }

    private fun retryScrobbles() {
        val settings = settingsState.value
        if (!settings.scrobblingEnabled || !settings.networking.lastFmTrackingEnabled || settings.networking.offlineMode) return
        val now = System.currentTimeMillis()
        val retained = loadQueue().mapNotNull { item ->
            if (item.nextRetryMs > now) return@mapNotNull item
            if (runCatching { submitScrobble(item) }.isSuccess) null
            else item.copy(
                attempts = (item.attempts + 1).coerceAtMost(MAX_ATTEMPTS),
                nextRetryMs = now + retryDelayMs(item.attempts + 1),
            ).takeIf { it.attempts < MAX_ATTEMPTS }
        }
        saveQueue(retained)
    }

    private fun submitScrobble(item: PendingScrobble) {
        val apiKey = System.getenv("INAMI_LASTFM_API_KEY")?.takeIf(String::isNotBlank) ?: error("Last.fm API key is unavailable")
        val secret = System.getenv("INAMI_LASTFM_SHARED_SECRET")?.takeIf(String::isNotBlank) ?: error("Last.fm secret is unavailable")
        val sessionKey = credentials.get("lastfm-session")?.takeIf(String::isNotBlank) ?: error("Last.fm is not connected")
        val params = mapOf(
            "method" to "track.scrobble",
            "api_key" to apiKey,
            "artist" to item.artist,
            "track" to item.track,
            "timestamp" to item.timestamp.toString(),
            "sk" to sessionKey,
        )
        val signature = md5(params.toSortedMap().entries.joinToString("") { it.key + it.value } + secret)
        val form = FormBody.Builder().apply {
            params.forEach(::add)
            add("api_sig", signature)
            add("format", "json")
        }.build()
        http.newCall(Request.Builder().url(LASTFM_URL).post(form).build()).execute().use { response ->
            check(response.isSuccessful) { "Last.fm returned HTTP ${response.code}" }
            val body = response.body?.string().orEmpty()
            check(!body.contains("\"error\"")) { "Last.fm rejected the scrobble" }
        }
    }

    private fun loadQueue(): List<PendingScrobble> = runCatching {
        json.decodeFromString<List<PendingScrobble>>(queuePreferences.get(QUEUE_KEY, "[]"))
    }.getOrDefault(emptyList())

    private fun saveQueue(items: List<PendingScrobble>) {
        queuePreferences.put(QUEUE_KEY, json.encodeToString(items))
        queuePreferences.flush()
    }

    override fun close() {
        session = null
        scope.cancel()
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
    }

    private data class PlaybackSession(
        val song: Song,
        val startedAtSec: Long,
        var maxPositionMs: Long = 0,
        var completed: Boolean = false,
        var recordedPartial: Boolean = false,
    )

    private companion object {
        const val LASTFM_URL = "https://ws.audioscrobbler.com/2.0/"
        const val QUEUE_KEY = "pending"
        const val MAX_QUEUE = 30
        const val MAX_ATTEMPTS = 8
        fun retryDelayMs(attempt: Int): Long = min(30L * 60_000L, 15_000L * (1L shl attempt.coerceIn(0, 7)))
        fun md5(value: String): String = MessageDigest.getInstance("MD5")
            .digest(value.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}

@Serializable
private data class PendingScrobble(
    val artist: String,
    val track: String,
    val timestamp: Long,
    val attempts: Int = 0,
    val nextRetryMs: Long = 0,
)
