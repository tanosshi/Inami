package com.tanos.inami.data.impl

import android.content.Context
import androidx.core.content.edit
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.NewReleaseRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.data.StreamedPlaysRepository
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.model.NewRelease
import com.tanos.inami.model.NewReleaseTrack
import com.tanos.inami.model.ReleaseType
import com.tanos.inami.network.deezer.DeezerReleaseService
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Singleton
internal class NewReleaseRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val deezer: DeezerReleaseService,
    private val playStatsDao: PlayStatsDao,
    private val historyDao: LastFmHistoryDao,
    private val sessionStore: LastFmSessionStore,
    private val streamedPlays: StreamedPlaysRepository,
    private val settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : NewReleaseRepository {
    /** Deezer is only contacted once its source plugin is installed. */
    private suspend fun deezerInstalled(): Boolean =
        settingsRepository.observeSettings().first().installedSources.options.any { it in DEEZER_OPTIONS }

    private val preferences by lazy { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) }
    private val lookups = Semaphore(PARALLEL_LOOKUPS)
    private val dismissed = MutableStateFlow<Set<Long>?>(null)
    private val dismissedMutex = Mutex()

    override suspend fun latestReleases(artists: List<String>, windowDays: Int, force: Boolean): List<NewRelease> =
        withContext(ioDispatcher) {
            if (!deezerInstalled()) return@withContext emptyList()
            val cutoff = LocalDate.now().minusDays(windowDays.toLong())
            val releases = coroutineScope {
                artists.distinctBy { it.trim().lowercase() }
                    .map { artist -> async { lookups.withPermit { latestFor(artist, force) } } }
                    .awaitAll()
            }
                .filterNotNull()
                .filter { release -> release.releaseDate.toLocalDateOrNull()?.let { !it.isBefore(cutoff) } == true }
            if (releases.isEmpty()) releases else releases.filterNot(heardIndex(releases)::covers)
        }

    override suspend fun tracks(release: NewRelease): List<NewReleaseTrack> = withContext(ioDispatcher) {
        if (!deezerInstalled()) return@withContext emptyList()
        runCatching { deezer.tracks(release.catalogId) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrDefault(emptyList())
            .map { NewReleaseTrack(it.title, it.artist.ifBlank { release.artistName }, it.durationMs, it.position) }
    }

    override fun observeDismissed(): Flow<Set<Long>> =
        dismissed.onStart { loadDismissed() }.filterNotNull().distinctUntilChanged()

    override suspend fun dismiss(catalogIds: Collection<Long>): Set<Long> {
        var added = emptySet<Long>()
        updateDismissed { current ->
            added = catalogIds.filterNotTo(LinkedHashSet()) { it in current }
            current + added
        }
        return added
    }

    override suspend fun restore(catalogIds: Collection<Long>) = updateDismissed { it - catalogIds.toSet() }

    private suspend fun updateDismissed(change: (Set<Long>) -> Set<Long>) = withContext(ioDispatcher) {
        dismissedMutex.withLock {
            val updated = change(loadDismissedLocked()).let { ids ->
                if (ids.size > MAX_DISMISSED) ids.toList().takeLast(MAX_DISMISSED).toSet() else ids
            }
            preferences.edit { putString(KEY_DISMISSED, updated.joinToString(",")) }
            dismissed.value = updated
        }
    }

    private suspend fun loadDismissed(): Set<Long> = withContext(ioDispatcher) { dismissedMutex.withLock { loadDismissedLocked() } }

    private fun loadDismissedLocked(): Set<Long> = dismissed.value ?: preferences.getString(KEY_DISMISSED, null)
        .orEmpty()
        .split(',')
        .mapNotNullTo(LinkedHashSet()) { it.trim().toLongOrNull() }
        .also { dismissed.value = it }

    /**
     * Everything the user already heard by these artists: plays on this device (skips count too), the downloaded
     * Last.fm history, and streamed songs. Each source is best effort; one failing never hides the section.
     */
    private suspend fun heardIndex(releases: List<NewRelease>): HeardReleaseIndex {
        val index = HeardReleaseIndex()
        val artists = releases.map { it.artistName.trim() }.filter(String::isNotEmpty).distinct()
        bestEffort {
            // The query binds the artist list twice.
            artists.chunked(MAX_SQL_ARGS / 2).forEach { batch ->
                playStatsDao.playedTracksByArtists(batch).forEach { index.add(it.artist, it.title, it.album) }
            }
        }
        sessionStore.profile.value?.username?.takeIf(String::isNotBlank)?.let { username ->
            bestEffort {
                artists.chunked(MAX_SQL_ARGS).forEach { batch ->
                    historyDao.aggregatesByArtists(username, batch).forEach { index.add(it.displayArtist, it.displayTitle, it.displayAlbum) }
                }
            }
        }
        bestEffort {
            streamedPlays.observeTopStreamed(STREAMED_LOOKUP).first().forEach { index.add(it.artist, it.title, null) }
        }
        return index
    }

    private inline fun bestEffort(block: () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    private suspend fun latestFor(artist: String, force: Boolean): NewRelease? {
        val key = KEY_PREFIX + artist.trim().lowercase()
        val cached = preferences.getString(key, null)?.let { runCatching { json.decodeFromString(CachedLookup.serializer(), it) }.getOrNull() }
        if (!force && cached != null && System.currentTimeMillis() - cached.savedAtMs < CACHE_TTL_MS) return cached.release
        val fresh = try {
            val match = deezer.findArtist(artist) ?: run {
                save(key, null)
                return null
            }
            deezer.releases(match.id)
                .filter { it.releaseDate.toLocalDateOrNull() != null }
                .maxByOrNull { it.releaseDate }
                ?.let { latest ->
                    NewRelease(
                        artistName = artist,
                        artistImageUrl = match.pictureUrl,
                        title = latest.title,
                        coverUrl = latest.coverUrl,
                        releaseDate = latest.releaseDate,
                        type = when (latest.recordType.lowercase()) {
                            "single" -> ReleaseType.SINGLE
                            "ep" -> ReleaseType.EP
                            else -> ReleaseType.ALBUM
                        },
                        catalogId = latest.id,
                    )
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return cached?.release
        }
        save(key, fresh)
        return fresh
    }

    private fun save(key: String, release: NewRelease?) {
        preferences.edit()
            .putString(key, json.encodeToString(CachedLookup.serializer(), CachedLookup(release, System.currentTimeMillis())))
            .apply()
    }

    @Serializable
    private data class CachedLookup(val release: NewRelease?, val savedAtMs: Long)

    private companion object {
        val DEEZER_OPTIONS = setOf(MetadataEnricherOption.COVERS_DEEZER, MetadataEnricherOption.ARTIST_IMAGES_DEEZER)
        const val PREFERENCES_NAME = "new_releases"
        const val KEY_PREFIX = "artist:"
        const val KEY_DISMISSED = "dismissed_releases"
        const val MAX_DISMISSED = 1_000
        const val PARALLEL_LOOKUPS = 3
        const val CACHE_TTL_MS = 24 * 60 * 60 * 1_000L
        const val MAX_SQL_ARGS = 900
        const val STREAMED_LOOKUP = 1_000
        val json = Json { ignoreUnknownKeys = true }

        fun String.toLocalDateOrNull(): LocalDate? = try {
            LocalDate.parse(this)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

/** A single counts as heard once its song was played; an album or EP once at least two of its songs were. */
internal class HeardReleaseIndex {
    private val tracks = HashSet<String>()
    private val albumTracks = HashMap<String, MutableSet<String>>()

    fun add(artist: String, title: String, album: String?) {
        val trackKey = LastFmTrackIdentity.looseKey(artist, title) ?: return
        tracks += trackKey
        album?.takeIf(String::isNotBlank)
            ?.let { LastFmTrackIdentity.looseKey(artist, it) }
            ?.let { albumKey -> albumTracks.getOrPut(albumKey) { HashSet() } += trackKey }
    }

    fun covers(release: NewRelease): Boolean {
        val key = LastFmTrackIdentity.looseKey(release.artistName, release.title) ?: return false
        val fromAlbum = albumTracks[key]?.size ?: 0
        return when (release.type) {
            ReleaseType.SINGLE -> key in tracks || fromAlbum > 0
            ReleaseType.EP, ReleaseType.ALBUM -> fromAlbum >= MIN_ALBUM_TRACKS_HEARD
        }
    }

    private companion object {
        const val MIN_ALBUM_TRACKS_HEARD = 2
    }
}
