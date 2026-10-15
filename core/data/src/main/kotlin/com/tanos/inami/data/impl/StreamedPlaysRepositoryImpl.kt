package com.tanos.inami.data.impl

import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.StreamedPlay
import com.tanos.inami.data.StreamedPlaysRepository
import com.tanos.inami.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Singleton
internal class StreamedPlaysRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : StreamedPlaysRepository {
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) }
    private val plays = MutableStateFlow<List<StreamedPlay>?>(null)
    private val mutex = Mutex()

    override fun observeTopStreamed(limit: Int): Flow<List<StreamedPlay>> =
        plays.onStart { ensureLoaded() }
            .filterNotNull()
            .map { entries ->
                entries.sortedWith(compareByDescending<StreamedPlay> { it.playCount }.thenByDescending { it.lastPlayedSec })
                    .take(limit)
            }

    override suspend fun record(song: Song, playedAtSec: Long) {
        val sourceUrl = song.streamSourceUrl?.takeIf(String::isNotBlank) ?: song.sourceUri.takeIf { it.startsWith("http") } ?: return
        if (song.title.isBlank()) return
        ensureLoaded()
        mutex.withLock {
            val current = plays.value.orEmpty()
            val key = streamedKey(song.title, song.artist)
            val existing = current.firstOrNull { streamedKey(it.title, it.artist) == key }
            val updated = StreamedPlay(
                title = song.title,
                artist = song.artist,
                artworkUri = song.artworkUri ?: existing?.artworkUri,
                sourceUrl = sourceUrl,
                backend = song.streamSourceBackend?.name ?: existing?.backend,
                durationMs = song.durationMs.takeIf { it > 0L } ?: existing?.durationMs ?: 0L,
                playCount = (existing?.playCount ?: 0) + 1,
                lastPlayedSec = playedAtSec,
            )
            val next = (listOf(updated) + current.filterNot { it === existing })
                .sortedByDescending { it.lastPlayedSec }
                .take(MAX_ENTRIES)
            plays.value = next
            withContext(ioDispatcher) {
                preferences.edit().putString(KEY_PLAYS, json.encodeToString(serializer, next)).apply()
            }
        }
    }

    private suspend fun ensureLoaded() {
        if (plays.value != null) return
        mutex.withLock {
            if (plays.value != null) return
            plays.value = withContext(ioDispatcher) {
                preferences.getString(KEY_PLAYS, null)
                    ?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }
                    .orEmpty()
            }
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "streamed_plays"
        const val KEY_PLAYS = "plays"
        const val MAX_ENTRIES = 300
        val json = Json { ignoreUnknownKeys = true }
        val serializer = ListSerializer(StreamedPlay.serializer())

        fun streamedKey(title: String, artist: String): String =
            "${artist.lowercase().filter(Char::isLetterOrDigit)}|${title.lowercase().filter(Char::isLetterOrDigit)}"
    }
}
