package com.tanos.inami.data.internal

import android.content.Context
import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.HistoryTrack
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Finds something to stream for history tracks that are not in the library. Tracks played as streams already carry
 * their link; scrobbled and removed songs are looked up on YouTube Music once and remembered, misses included, so
 * every refresh does not search again.
 */
@Singleton
internal class HistoryTrackStreams @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val youtubeMusic: Lazy<YouTubeMusicRepository>,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    private val mutex = Mutex()
    private var cache: MutableMap<String, CachedStream>? = null

    suspend fun canStream(): Boolean {
        val current = settings.observeSettings().first()
        return current.streamingEnabled && !current.networking.offlineMode
    }

    /**
     * [tracks] that can be streamed, in order, each with its link and cover. Tracks with no link are looked up, at
     * most [maxLookups] of them per call; the rest are left out until a later call.
     */
    suspend fun playable(tracks: List<HistoryTrack>, maxLookups: Int = MAX_LOOKUPS_PER_CALL): List<HistoryTrack> {
        if (tracks.isEmpty() || !canStream()) return emptyList()
        val nowSec = System.currentTimeMillis() / 1_000L
        val known = loadCache()
        val toLookUp = tracks
            .filter { it.sourceUrl.isNullOrBlank() && known[it.key]?.isFresh(nowSec) != true }
            .distinctBy(HistoryTrack::key)
            .take(maxLookups)
        if (toLookUp.isNotEmpty()) {
            val gate = Semaphore(LOOKUP_CONCURRENCY)
            val found = coroutineScope {
                toLookUp.map { track -> async { track.key to gate.withPermit { lookUp(track, nowSec) } } }.awaitAll()
            }
            store(found)
        }
        val cached = loadCache()
        return tracks.mapNotNull { track ->
            if (!track.sourceUrl.isNullOrBlank()) return@mapNotNull track
            val stream = cached[track.key]?.takeIf { it.url != null } ?: return@mapNotNull null
            track.copy(
                sourceUrl = stream.url,
                artworkUrl = track.artworkUrl ?: stream.artworkUrl,
                durationMs = track.durationMs.takeIf { it > 0L } ?: stream.durationMs,
            )
        }
    }

    private suspend fun lookUp(track: HistoryTrack, nowSec: Long): CachedStream {
        val result = try {
            youtubeMusic.get().searchTrack("${track.artist} ${track.title}".trim()).getOrNull()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Lookup failed for ${track.title}", error)
            null
        }
        val wanted = RemoteTrack(
            sourceId = track.key,
            sourceUrl = "",
            title = track.title,
            artist = track.artist,
            durationMs = track.durationMs,
            backend = StreamSource.NEWPIPE,
        )
        // Only the same song counts: another title or a far longer upload is a different recording.
        val match = result?.let { pickAnotherCopy(wanted, listOf(it), excludedIds = emptySet()) }
        return CachedStream(
            url = match?.sourceUrl,
            artworkUrl = match?.thumbnailUrl,
            durationMs = match?.durationMs ?: 0L,
            checkedAtSec = nowSec,
        )
    }

    private suspend fun loadCache(): Map<String, CachedStream> = mutex.withLock {
        cache ?: withContext(ioDispatcher) {
            preferences.getString(KEY_STREAMS, null)
                ?.let { runCatching { json.decodeFromString(cacheSerializer, it) }.getOrNull() }
                .orEmpty()
                .toMutableMap()
        }.also { cache = it }
    }

    private suspend fun store(found: List<Pair<String, CachedStream>>) {
        val snapshot = mutex.withLock {
            val current = cache ?: mutableMapOf()
            found.forEach { (key, stream) -> current[key] = stream }
            if (current.size > MAX_CACHED) {
                current.entries.sortedBy { it.value.checkedAtSec }.take(current.size - MAX_CACHED)
                    .forEach { current.remove(it.key) }
            }
            cache = current
            current.toMap()
        }
        withContext(ioDispatcher) {
            preferences.edit().putString(KEY_STREAMS, json.encodeToString(cacheSerializer, snapshot)).apply()
        }
    }

    @Serializable
    private data class CachedStream(
        val url: String? = null,
        val artworkUrl: String? = null,
        val durationMs: Long = 0L,
        val checkedAtSec: Long = 0L,
    ) {
        /** A found link is kept; a miss is tried again after a week, when the catalog may have it. */
        fun isFresh(nowSec: Long): Boolean = url != null || nowSec - checkedAtSec < MISS_RETRY_SEC
    }

    private companion object {
        const val TAG = "HistoryTrackStreams"
        const val PREFERENCES = "history_track_streams"
        const val KEY_STREAMS = "streams"
        const val MAX_LOOKUPS_PER_CALL = 24
        const val LOOKUP_CONCURRENCY = 3
        const val MAX_CACHED = 2_000
        const val MISS_RETRY_SEC = 7L * 86_400L
        val json = Json { ignoreUnknownKeys = true }
        val cacheSerializer = MapSerializer(String.serializer(), CachedStream.serializer())
    }
}
