package com.tanos.inami.data.internal

import android.content.Context
import android.content.SharedPreferences
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.NoSourceAnsweredException
import com.tanos.inami.data.OnlineLookup
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.fetchers.RequestOutcome
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.LastFmAlbumPlayCount
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmHomeFeed
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmSimilarArtist
import com.tanos.inami.model.LastFmSimilarTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.lastfm.LastFmDebugLog
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One image Last.fm left blank: a track (title set), an album (album set) or an artist photo ([artistPhoto]). */
internal data class CoverTarget(
    val artist: String,
    val title: String?,
    val album: String?,
    val durationMs: Long = 0L,
    val artistPhoto: Boolean = false,
) {
    val key: String = when {
        artistPhoto -> "r|${norm(artist)}"
        title != null -> "t|${norm(artist)}|${norm(title)}"
        else -> "a|${norm(artist)}|${norm(album.orEmpty())}"
    }

    private companion object {
        fun norm(value: String) = value.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
    }
}

/**
 * Covers for Last.fm tracks and albums, found through the metadata enrichers the user has enabled (iTunes,
 * Bandcamp, MusicBrainz / Cover Art Archive, custom cover providers), then Last.fm's own album art, then the picture of
 * the upload that would play, for songs no store sells. Hits persist across launches; misses are retried after a while or as soon as the enabled sources change.
 */
@Singleton
internal class LastFmArtworkResolver @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val metadataFetcher: MetadataFetcher,
    private val catalog: LastFmCatalogSource,
    private val settingsRepository: SettingsRepository,
    private val metadataCacheDao: MetadataCacheDao,
    private val streaming: dagger.Lazy<StreamingRepository>,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val loadMutex = Mutex()
    private val permits = Semaphore(MAX_PARALLEL_LOOKUPS)
    private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()

    /** Lookups no source answered: tried again soon and never stored as "has no cover". */
    private val unanswered = ConcurrentHashMap<String, Long>()

    @Volatile
    private var entries: ConcurrentHashMap<String, String>? = null

    @Volatile
    private var preferences: SharedPreferences? = null

    private val libraryMutex = Mutex()

    @Volatile
    private var libraryImages: Pair<Long, Map<String, String>>? = null

    suspend fun cached(targets: Collection<CoverTarget>): Map<String, String> {
        if (targets.isEmpty()) return emptyMap()
        val store = store()
        return buildMap {
            targets.forEach { target -> store[target.key]?.takeUnless { it.startsWith(MISS) }?.let { put(target.key, it) } }
        }
    }

    suspend fun resolveAll(targets: List<CoverTarget>, onWave: suspend (Map<String, String>) -> Unit) = coroutineScope {
        val unique = targets.distinctBy(CoverTarget::key)
        if (unique.isEmpty()) return@coroutineScope
        val found = Channel<Pair<String, String>>(Channel.UNLIMITED)
        // Workers take the list from the top, which is what the screen shows first. Leaving the screen stops them,
        // so rows nobody looks at don't hold up the next list.
        val next = AtomicInteger()
        val lookups = List(minOf(MAX_PARALLEL_LOOKUPS, unique.size)) {
            launch {
                while (true) {
                    val target = unique.getOrNull(next.getAndIncrement()) ?: break
                    resolve(target)?.let { found.send(target.key to it) }
                }
            }
        }
        launch {
            lookups.joinAll()
            found.close()
        }
        for (first in found) {
            val batch = hashMapOf(first)
            delay(WAVE_BATCH_MS)
            while (true) batch += found.tryReceive().getOrNull() ?: break
            onWave(batch)
        }
    }

    suspend fun resolve(target: CoverTarget): String? {
        if (target.artist.isBlank() || (!target.artistPhoto && target.title.isNullOrBlank() && target.album.isNullOrBlank())) return null
        val store = store()
        store[target.key]?.takeUnless { it.startsWith(MISS) }?.let { return it }
        if (target.artistPhoto) {
            libraryArtistImage(target.artist)?.let { url ->
                remember(target.key, url)
                return url
            }
        }
        val settings = settingsRepository.observeSettings().first()
        if (settings.networking.isOffline) return null
        val options = settings.metadataEnricherOptions.ifEmpty { MetadataEnricherOption.entries.toSet() }
        val providers = settings.customMetadataProviders.filter { it.enabled && it.category == CustomProviderCategory.COVERS }
        val useEnricher = settings.looksUp(EnrichmentContext.LAST_FM)
        val useUploads = useEnricher && target.title != null && streaming.get().isAvailable
        val signature = signatureOf(options, providers) + (if (useEnricher) "" else "-lastfm-only") + if (useUploads) "-uploads" else ""
        if (store[target.key]?.let { isFreshMiss(it, signature) } == true) return null
        val now = System.currentTimeMillis()
        if (unanswered[target.key]?.let { now - it < UNANSWERED_RETRY_MS } == true) return null

        val request = inFlight.computeIfAbsent(target.key) {
            appScope.async(ioDispatcher) {
                // Kept by the lookup itself: whoever asked may have left the screen before the answer came.
                keepAnswer(
                    target.key,
                    signature,
                    permits.withPermit {
                        withTimeoutOrNull(LOOKUP_TIMEOUT_MS) {
                            metadataFetcher.withOutcome { find(target, options, providers, useEnricher, useUploads) }
                        }
                    },
                )
            }
        }
        request.invokeOnCompletion { inFlight.remove(target.key, request) }
        return request.await()
    }

    private suspend fun keepAnswer(key: String, signature: String, outcome: RequestOutcome<Lookup>?): String? {
        val url = outcome?.value?.url
        if (url == null && !(outcome?.conclusive == true && outcome.value.answered)) {
            unanswered[key] = System.currentTimeMillis()
            return null
        }
        unanswered.remove(key)
        remember(key, url ?: "$MISS|$signature|${System.currentTimeMillis()}")
        return url
    }

    private suspend fun find(
        target: CoverTarget,
        options: Set<MetadataEnricherOption>,
        providers: List<CustomMetadataProvider>,
        useEnricher: Boolean,
        useUploads: Boolean,
    ): Lookup = try {
        val title = target.title
        val album = target.album?.takeIf(String::isNotBlank)
        if (target.artistPhoto) {
            val url = if (useEnricher) metadataFetcher.fetchArtistImage(target.artist, options)?.takeIf(String::isNotBlank) else null
            Lookup(url, answered = true)
        } else {
            raceCover(target, title, album, options, providers, useEnricher, useUploads)
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        LastFmDebugLog.w("artwork", "Cover lookup failed for ${target.key.take(120)}", error)
        Lookup(url = null, answered = false)
    }

    private class Lookup(val url: String?, val answered: Boolean)

    private suspend fun raceCover(
        target: CoverTarget,
        title: String?,
        album: String?,
        options: Set<MetadataEnricherOption>,
        providers: List<CustomMetadataProvider>,
        useEnricher: Boolean,
        useUploads: Boolean,
    ): Lookup = coroutineScope {
        val enricher = async {
            if (!useEnricher) {
                null
            } else if (title != null) {
                val durationMs = target.durationMs.takeIf { it > 0L }
                metadataFetcher.quickTrackCover(target.artist, title, durationMs, options) ?: metadataFetcher.fetchCover(
                    input = MetadataInput(
                        title = title,
                        artist = target.artist,
                        album = album.orEmpty(),
                        durationMs = durationMs,
                    ),
                    options = options,
                    customProviders = providers,
                )?.takeIf { sameArtist(target.artist, it.artist) }?.artworkUrl
            } else {
                metadataFetcher.fetchAlbumCover(target.artist, album.orEmpty(), options, providers)
            }?.takeIf(String::isNotBlank)
        }
        val lastFmAlbum = async { album?.let { catalog.albumInfo(target.artist, it, null)?.artworkUrl }?.takeIf(String::isNotBlank) }
        val lastFmTrack = async { title?.let { catalog.trackInfo(target.artist, it, null)?.artworkUrl }?.takeIf(String::isNotBlank) }
        var uploadsAnswered = true
        val upload = async {
            if (!useUploads || title == null) return@async null
            val stores = withTimeoutOrNull(STORES_HEAD_START_MS) { listOf(enricher, lastFmAlbum, lastFmTrack).awaitAll() }
            if (stores?.any { it != null } == true) return@async null
            uploadPicture(target, title).also { uploadsAnswered = it.answered }.url
        }
        val racers = listOf(enricher, lastFmAlbum, lastFmTrack, upload)
        val winner = firstNonNull(racers)
        val result = when {
            winner == null -> null
            winner.first == enricher -> winner.second
            else -> withTimeoutOrNull(ENRICHER_GRACE_MS) { enricher.await() } ?: winner.second
        }
        racers.forEach { it.cancel() }
        Lookup(result, answered = uploadsAnswered)
    }

    /** Playing the song later uses the upload found here, so the search is not wasted. */
    private suspend fun uploadPicture(target: CoverTarget, title: String): Lookup {
        val song = OnlineLookup.spec(title, target.artist, durationMs = target.durationMs)
        val found = streaming.get().playableTrack(
            RemoteTrack(
                sourceId = song.id,
                sourceUrl = song.sourceUrl.orEmpty(),
                title = title,
                artist = target.artist,
                durationMs = target.durationMs,
                thumbnailUrl = null,
                backend = StreamSource.NEWPIPE,
            ),
        )
        return Lookup(
            url = found.getOrNull()?.thumbnailUrl?.takeIf(String::isNotBlank),
            answered = found.exceptionOrNull() !is NoSourceAnsweredException,
        )
    }

    private suspend fun firstNonNull(racers: List<Deferred<String?>>): Pair<Deferred<String?>, String>? {
        val pending = racers.toMutableList()
        while (pending.isNotEmpty()) {
            val (racer, value) = select { pending.forEach { racer -> racer.onAwait { racer to it } } }
            pending.remove(racer)
            if (value != null) return racer to value
        }
        return null
    }

    /** Photos the enricher already found for library artists, so a Last.fm artist the user owns costs no request. */
    private suspend fun libraryArtistImage(artist: String): String? {
        val now = System.currentTimeMillis()
        val images = libraryImages?.takeIf { now - it.first < LIBRARY_IMAGES_TTL_MS }?.second
            ?: libraryMutex.withLock {
                libraryImages?.takeIf { now - it.first < LIBRARY_IMAGES_TTL_MS }?.second
                    ?: withContext(ioDispatcher) {
                        runCatching { metadataCacheDao.observeArtistImages().first() }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrDefault(emptyList())
                            .associate { artistKey(it.artist) to it.imageUrl }
                    }.also { libraryImages = now to it }
            }
        return images[artistKey(artist)]?.takeIf(String::isNotBlank)
    }

    private fun artistKey(value: String): String = value.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

    private suspend fun store(): ConcurrentHashMap<String, String> {
        entries?.let { return it }
        return loadMutex.withLock {
            entries ?: withContext(ioDispatcher) {
                val prefs = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                preferences = prefs
                ConcurrentHashMap<String, String>().apply {
                    prefs.all.forEach { (key, value) -> (value as? String)?.let { put(key, it) } }
                }
            }.also { entries = it }
        }
    }

    private suspend fun remember(key: String, value: String) {
        val store = store()
        store[key] = value
        val prefs = preferences ?: return
        withContext(ioDispatcher) {
            val editor = prefs.edit()
            if (store.size > MAX_ENTRIES) {
                val misses = store.filterValues { it.startsWith(MISS) }.keys
                val evicted = if (store.size - misses.size > MAX_ENTRIES) store.keys.take(store.size / 2) else misses
                evicted.filter { it != key }.forEach { evictedKey ->
                    store.remove(evictedKey)
                    editor.remove(evictedKey)
                }
            }
            editor.putString(key, value).apply()
        }
    }

    private fun isFreshMiss(value: String, signature: String): Boolean {
        if (!value.startsWith(MISS)) return false
        val parts = value.split('|')
        val missedAt = parts.getOrNull(2)?.toLongOrNull() ?: return false
        return parts.getOrNull(1) == signature && System.currentTimeMillis() - missedAt < MISS_RETRY_MS
    }

    private fun signatureOf(options: Set<MetadataEnricherOption>, providers: List<CustomMetadataProvider>): String =
        (options.map { it.name }.sorted() + providers.map { it.id }.sorted()).joinToString(",").hashCode().toString(36)

    private fun sameArtist(expected: String, found: String): Boolean {
        val wanted = SoulseekMatching.tokenize(expected)
        if (wanted.isEmpty()) return false
        val actual = SoulseekMatching.tokenize(found).toSet()
        return wanted.count { it in actual }.toDouble() / wanted.size >= ARTIST_MATCH_RATIO
    }

    private companion object {
        const val PREFERENCES = "lastfm_artwork_cache"
        const val MISS = "miss"
        const val MAX_ENTRIES = 2_000
        const val MAX_PARALLEL_LOOKUPS = 6
        const val WAVE_BATCH_MS = 120L
        const val ENRICHER_GRACE_MS = 700L
        const val STORES_HEAD_START_MS = 2_500L
        const val LOOKUP_TIMEOUT_MS = 12_000L
        const val UNANSWERED_RETRY_MS = 60_000L
        const val MISS_RETRY_MS = 6 * 60 * 60 * 1_000L
        const val ARTIST_MATCH_RATIO = 0.5
        const val LIBRARY_IMAGES_TTL_MS = 10 * 60 * 1_000L
    }
}

internal fun LastFmRecentTrack.coverTarget() = CoverTarget(artist, name, album)

internal fun LastFmTrackPlayCount.coverTarget() = CoverTarget(artist, name, null)

internal fun LastFmSimilarTrack.coverTarget() = CoverTarget(artist, title, null, durationMs)

internal fun LastFmAlbumPlayCount.coverTarget() = CoverTarget(artist, null, name)

internal fun LastFmSimilarArtist.photoTarget() = CoverTarget(name, null, null, artistPhoto = true)

internal fun LastFmArtistPlayCount.photoTarget() = CoverTarget(name, null, null, artistPhoto = true)

private fun List<LastFmArtistPlayCount>.withArtistPhotos(photos: Map<String, String>): List<LastFmArtistPlayCount> =
    map { artist ->
        if (artist.artworkUrl.isNullOrBlank()) photos[artist.photoTarget().key]?.let { artist.copy(artworkUrl = it) } ?: artist else artist
    }

internal fun List<LastFmSimilarArtist>.withPhotos(photos: Map<String, String>): List<LastFmSimilarArtist> =
    if (photos.isEmpty()) this else map { artist ->
        if (artist.imageUrl.isNullOrBlank()) photos[artist.photoTarget().key]?.let { artist.copy(imageUrl = it) } ?: artist else artist
    }

internal fun LastFmHomeFeed.missingCovers(): List<CoverTarget> {
    val rows = listOf(
        listOfNotNull(nowPlaying?.takeIf { it.artworkUrl.isNullOrBlank() }?.coverTarget()),
        recentTracks.filter { it.artworkUrl.isNullOrBlank() }.map { it.coverTarget() },
        weeklyTracks.filter { it.artworkUrl.isNullOrBlank() }.map { it.coverTarget() },
        discover.filter { it.artworkUrl.isNullOrBlank() }.map { it.coverTarget() },
        lovedTracks.filter { it.artworkUrl.isNullOrBlank() }.map { it.coverTarget() },
        weeklyArtists.filter { it.artworkUrl.isNullOrBlank() }.map { it.photoTarget() },
    )
    return rows.flatMap { it.take(FIRST_SCREEN_COVERS) } + rows.flatMap { it.drop(FIRST_SCREEN_COVERS) }
}

private const val FIRST_SCREEN_COVERS = 5

internal fun LastFmHomeFeed.withCovers(covers: Map<String, String>): LastFmHomeFeed {
    if (covers.isEmpty()) return this
    return copy(
        nowPlaying = nowPlaying?.withCover(covers),
        recentTracks = recentTracks.map { it.withCover(covers) },
        weeklyTracks = weeklyTracks.map { it.withCover(covers) },
        discover = discover.map { track ->
            if (track.artworkUrl.isNullOrBlank()) covers[track.coverTarget().key]?.let { track.copy(artworkUrl = it) } ?: track else track
        },
        lovedTracks = lovedTracks.map { it.withCover(covers) },
        weeklyArtists = weeklyArtists.withArtistPhotos(covers),
    )
}

internal fun ProfileUiState.missingCovers(): List<CoverTarget> = buildList {
    recentTracks.filter { it.artworkUrl.isNullOrBlank() }.forEach { add(it.coverTarget()) }
    topAlbums.filter { it.artworkUrl.isNullOrBlank() }.forEach { add(it.coverTarget()) }
    topTracks.filter { it.artworkUrl.isNullOrBlank() }.forEach { add(it.coverTarget()) }
    topArtists.filter { it.artworkUrl.isNullOrBlank() }.forEach { add(it.photoTarget()) }
}

internal fun ProfileUiState.withCovers(covers: Map<String, String>): ProfileUiState {
    if (covers.isEmpty()) return this
    return copy(
        recentTracks = recentTracks.map { it.withCover(covers) },
        topTracks = topTracks.map { it.withCover(covers) },
        topArtists = topArtists.withArtistPhotos(covers),
        topAlbums = topAlbums.map { album ->
            if (album.artworkUrl.isNullOrBlank()) covers[album.coverTarget().key]?.let { album.copy(artworkUrl = it) } ?: album else album
        },
    )
}

internal fun List<LastFmTrackPlayCount>.withCovers(covers: Map<String, String>): List<LastFmTrackPlayCount> =
    if (covers.isEmpty()) this else map { it.withCover(covers) }

internal fun List<LastFmRecentTrack>.withRecentCovers(covers: Map<String, String>): List<LastFmRecentTrack> =
    if (covers.isEmpty()) this else map { it.withCover(covers) }

private fun LastFmRecentTrack.withCover(covers: Map<String, String>): LastFmRecentTrack =
    if (artworkUrl.isNullOrBlank()) covers[coverTarget().key]?.let { copy(artworkUrl = it) } ?: this else this

private fun LastFmTrackPlayCount.withCover(covers: Map<String, String>): LastFmTrackPlayCount =
    if (artworkUrl.isNullOrBlank()) covers[coverTarget().key]?.let { copy(artworkUrl = it) } ?: this else this
