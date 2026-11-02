package com.tanos.inami.feature.shell

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository

import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull


data class ArtistOnlineUiState(
    val settingsLoaded: Boolean = false,
    val artistScreensEnabled: Boolean = false,
    val onlineSongsEnabled: Boolean = false,
    val offlineMode: Boolean = false,
    val displayName: String? = null,
    val imageUrl: String? = null,
    val isLoading: Boolean = false,
    val hasMoreSongs: Boolean = true,
    val songs: List<RemoteTrack> = emptyList(),
    val resolvingIds: Set<String> = emptySet(),
    val message: String? = null,
)


open class ArtistDetailStateModel(
    private val streamingRepository: StreamingRepository,
    private val settingsRepository: SettingsRepository,
    private val playerController: PlayerController,
    private val playSoulseek: suspend (track: RemoteTrack, pool: List<RemoteTrack>) -> Unit,
    private val playerResolvesPending: Boolean = false,
) : ViewModel() {
    private val _state = MutableStateFlow(ArtistOnlineUiState())
    val state: StateFlow<ArtistOnlineUiState> = _state.asStateFlow()
    private var searchJob: Job? = null
    private var canonicalNameJob: Job? = null
    private var artistImageJob: Job? = null
    private var metadataJob: Job? = null
    private var prefetchJob: Job? = null
    private var queueJob: Job? = null
    private var pendingPlayShuffle: Boolean? = null
    private var loadedArtist: String? = null
    private var requestedLimit: Int = ONLINE_SONG_LIMIT

    init {
        viewModelScope.launch {
            settingsRepository.observeSettings().collectLatest { settings ->
                val networkEnabled = !settings.networking.offlineMode
                val onlineSongsEnabled = networkEnabled &&
                    (settings.streamingEnabled || settings.soundCloudSearchEnabled || settings.soulseekSearchEnabled)
                val artistScreensEnabled = networkEnabled &&
                    (onlineSongsEnabled || settings.deezerArtistSearchEnabled)
                _state.update {
                    it.copy(
                        settingsLoaded = true,
                        artistScreensEnabled = artistScreensEnabled,
                        onlineSongsEnabled = onlineSongsEnabled,
                        offlineMode = !networkEnabled,
                        songs = if (onlineSongsEnabled) it.songs else emptyList(),
                        isLoading = if (onlineSongsEnabled) it.isLoading else false,
                        hasMoreSongs = onlineSongsEnabled && it.hasMoreSongs,
                    )
                }
                if (onlineSongsEnabled) {
                    loadedArtist?.let { load(it, requestedLimit) }
                } else {
                    searchJob?.cancel()
                    metadataJob?.cancel()
                    prefetchJob?.cancel()
                }
                if (!artistScreensEnabled) {
                    canonicalNameJob?.cancel()
                    artistImageJob?.cancel()
                }
            }
        }
    }

    fun load(artistName: String, limit: Int = ONLINE_SONG_LIMIT) {
        val name = artistName.trim()
        if (name.isBlank()) return
        val normalizedLimit = limit.coerceIn(1, MAX_ONLINE_SONG_LIMIT)
        val artistChanged = loadedArtist != name
        val limitChanged = requestedLimit != normalizedLimit
        if (!artistChanged && !limitChanged && (state.value.isLoading || state.value.songs.isNotEmpty())) return
        loadedArtist = name
        requestedLimit = normalizedLimit
        if (artistChanged) {
            pendingPlayShuffle = null
            metadataJob?.cancel()
            enrichments.values.forEach { it.lookup.cancel() }
            enrichments.clear()
            prefetchJob?.cancel()
            _state.update {
                it.copy(displayName = null, imageUrl = null, songs = emptyList(), hasMoreSongs = true)
            }
            canonicalNameJob?.cancel()
            canonicalNameJob = viewModelScope.launch {
                if (!anyOnlineProviderEnabled()) return@launch
                val canonical = runCatching { streamingRepository.canonicalizeArtistName(name) }.getOrNull()
                if (loadedArtist == name && !canonical.isNullOrBlank()) {
                    _state.update { it.copy(displayName = canonical) }
                }
            }
            artistImageJob?.cancel()
            artistImageJob = viewModelScope.launch {
                if (!anyOnlineProviderEnabled()) return@launch
                runCatching {
                    streamingRepository.searchArtists(name, limit = 3).first { it !is InamiResult.Loading }
                }.getOrNull()
                    ?.let { it as? InamiResult.Success }
                    ?.data
                    ?.firstOrNull { it.name.equals(name, ignoreCase = true) && !it.imageUrl.isNullOrBlank() }
                    ?.let { artist ->
                        if (loadedArtist == name) _state.update { it.copy(imageUrl = artist.imageUrl) }
                    }
            }
        }
        searchJob?.cancel()
        if (!state.value.onlineSongsEnabled) return
        searchJob = viewModelScope.launch {
            streamingRepository.search(name, normalizedLimit).collectLatest { result ->
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (loadedArtist != name || requestedLimit != normalizedLimit) return@collectLatest
                when (result) {
                    InamiResult.Loading -> _state.update { it.copy(isLoading = true, message = null) }
                    is InamiResult.Success -> {
                        val expected = name.normalizedArtist()
                        val matched = result.data
                            .filter { track -> track.matchesArtist(expected) }
                            .dedupeArtistTracks()
                        // Providers may return more than asked for; a page never grows past what was requested.
                        // Raw upload titles ("【MV】song / singer") never reach the screen: songs appear once cleaned.
                        _state.update { it.copy(isLoading = true, message = null) }
                        val songs = enrichAll(matched.take(normalizedLimit)).dedupeArtistTracks()
                        if (loadedArtist != name || requestedLimit != normalizedLimit) return@collectLatest
                        val previousSize = state.value.songs.size
                        val hasMore = (matched.size > normalizedLimit && normalizedLimit < MAX_ONLINE_SONG_LIMIT) || artistHasMoreSongs(
                            previousSize = previousSize,
                            resultSize = songs.size,
                            requestedLimit = normalizedLimit,
                            maxLimit = MAX_ONLINE_SONG_LIMIT,
                        )
                        prefetchStreams(songs)
                        _state.update {
                            it.copy(isLoading = false, songs = songs, hasMoreSongs = hasMore)
                        }
                        pendingPlayShuffle?.let { shuffle ->
                            pendingPlayShuffle = null
                            if (songs.isNotEmpty()) playAll(emptyList(), shuffle)
                        }
                    }
                    is InamiResult.Error -> _state.update {
                        it.copy(isLoading = false, message = result.throwable.userMessage)
                    }
                }
            }
        }
    }

    fun loadMoreOnlineSongs() {
        if (state.value.isLoading || !state.value.hasMoreSongs) return
        loadedArtist?.let { load(it, requestedLimit + ONLINE_SONG_LIMIT) }
    }

    fun loadAllOnlineSongs() {
        loadedArtist?.let { load(it, MAX_ONLINE_SONG_LIMIT) }
    }

    fun play(track: RemoteTrack) {
        queueJob?.cancel()
        if (track.backend == StreamSource.SOULSEEK) {
            queueJob = viewModelScope.launch {
                try { playSoulseek(track, state.value.songs) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { _state.update { it.copy(message = error.userMessage) } }
            }
            return
        }
        val tracks = state.value.songs.filter { it.backend != StreamSource.SOULSEEK }
            .takeIf { tracks -> tracks.any { it.sourceId == track.sourceId } } ?: listOf(track)
        playerController.setPendingStreamQueue(tracks.map { it.toPendingStreamSpec() },
            tracks.indexOfFirst { it.sourceId == track.sourceId })
        resolveSelected(track)
    }

    fun playAll(localSongs: List<Song>, shuffle: Boolean = false) {
        if (localSongs.isEmpty() && state.value.songs.isEmpty() && state.value.isLoading) {
            pendingPlayShuffle = shuffle
            return
        }
        queueJob?.cancel()
        val local = if (shuffle) localSongs.shuffled() else localSongs
        val remote = state.value.songs.filter { it.backend != StreamSource.SOULSEEK }
            .let { if (shuffle) it.shuffled() else it }
        val specs = local.map { it.toSpec() } + remote.map { it.toPendingStreamSpec() }
        if (specs.isEmpty()) {
            state.value.songs.firstOrNull { it.backend == StreamSource.SOULSEEK }?.let(::play)
            return
        }
        if (local.isNotEmpty()) {
            playerController.setQueue(specs, 0)
            playerController.play()
        } else {
            playerController.setPendingStreamQueue(specs, 0)
            resolveSelected(remote.first())
        }
    }

    private fun resolveSelected(track: RemoteTrack) {
        if (playerResolvesPending) return
        _state.update { it.copy(resolvingIds = setOf(track.sourceId), message = null) }
        queueJob = viewModelScope.launch {
            try {
                when (val result = streamingRepository.resolveToSpec(track)) {
                    is InamiResult.Success -> {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        playerController.replaceCurrentIfStream(track.sourceId, result.data)
                    }
                    is InamiResult.Error -> throw result.throwable
                    InamiResult.Loading -> Unit
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update { it.copy(message = error.userMessage ?: "Could not play this song") }
            } finally {
                if (queueJob === kotlinx.coroutines.currentCoroutineContext()[Job]) {
                    _state.update { it.copy(resolvingIds = emptySet()) }
                }
            }
        }
    }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun enqueue(track: RemoteTrack) {
        if (track.backend == StreamSource.SOULSEEK) return
        viewModelScope.launch {
            runCatching { resolveAndEnqueue(track) }
                .onSuccess { _state.update { it.copy(message = "Added \"${track.title}\" to the queue") } }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    _state.update { it.copy(message = error.userMessage ?: "Couldn't add this song to the queue") }
                }
        }
    }

    private suspend fun resolveAndEnqueue(track: RemoteTrack) {
        when (val result = streamingRepository.resolveToSpec(track)) {
            is InamiResult.Success -> playerController.enqueueResolved(result.data)
            is InamiResult.Error -> throw result.throwable
            InamiResult.Loading -> Unit
        }
    }

    private fun RemoteTrack.toPendingStreamSpec(): MediaItemSpec =
        MediaItemSpec(
            id = if (playerResolvesPending) "${backend.name}:$sourceId" else sourceId,
            uri = sourceUrl,
            title = title,
            artist = artist ?: "Unknown Artist",
            album = album.orEmpty(),
            durationMs = durationMs,
            artworkUri = thumbnailUrl,
            source = com.tanos.inami.model.SongSource.STREAM,
            sourceUrl = sourceUrl,
            sourceBackend = backend.name,
        )

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
    )

    /**
     * Search re-emits every few hundred ms while covers and Soulseek peers arrive, restarting the collector, so each
     * lookup lives outside it and a restart awaits the same work. Lookups block on network calls that ignore
     * cancellation, so the budget bounds the wait, never the lookup, and counts from when the lookup started.
     */
    private suspend fun enrichAll(songs: List<RemoteTrack>): List<RemoteTrack> {
        val enrich = settingsRepository.observeSettings().first().enricherBehavior
            .allows(com.tanos.inami.model.EnrichmentContext.ARTIST_PAGES)
        if (!enrich) return songs.map(streamingRepository::normalizeTrackMetadata)
        val lookups = songs.map { track ->
            enrichments.getOrPut(track.sourceId) {
                Enrichment(
                    lookup = viewModelScope.async {
                        runCatching { streamingRepository.cleanTrackMetadata(track) }.getOrNull()
                    },
                    startedAtNanos = System.nanoTime(),
                )
            }
        }
        return songs.zip(lookups) { track, enrichment ->
            val leftMs = ENRICH_BUDGET_MS - (System.nanoTime() - enrichment.startedAtNanos) / 1_000_000L
            val cleaned = if (enrichment.lookup.isCompleted || leftMs > 0L) {
                withTimeoutOrNull(leftMs.coerceAtLeast(1L)) { enrichment.lookup.await() }
            } else {
                null
            }
            cleaned ?: streamingRepository.normalizeTrackMetadata(track)
        }
    }

    private class Enrichment(val lookup: Deferred<RemoteTrack?>, val startedAtNanos: Long)

    private val enrichments = HashMap<String, Enrichment>()

    private fun prefetchStreams(songs: List<RemoteTrack>) {
        if (playerResolvesPending) return
        prefetchJob?.cancel()
        val targets = songs.filter { it.backend != StreamSource.SOULSEEK }.take(PRERESOLVE_COUNT)
        if (targets.isEmpty()) return
        prefetchJob = viewModelScope.launch {
            targets.forEach { track ->
                launch { runCatching { streamingRepository.resolveToSpec(track) } }
            }
        }
    }

    /** Guards network lookups so a fully-local artist page never makes online requests. */
    private suspend fun anyOnlineProviderEnabled(): Boolean =
        settingsRepository.observeSettings().first().let {
            !it.networking.offlineMode &&
                (it.streamingEnabled || it.soundCloudSearchEnabled || it.soulseekSearchEnabled || it.deezerArtistSearchEnabled)
        }

    private fun RemoteTrack.matchesArtist(expected: String): Boolean {
        val actual = artist.orEmpty().normalizedArtist()
        return actual.isNotBlank() &&
            (actual == expected || actual.contains(expected) || expected.contains(actual))
    }

    private fun String.normalizedArtist(): String = lowercase()
        .replace(NonAlphanumericRun, " ")
        .trim()

    private companion object {
        const val ONLINE_SONG_LIMIT = 10
        const val ENRICH_BUDGET_MS = 2_500L
        const val MAX_ONLINE_SONG_LIMIT = 50
        const val PRERESOLVE_COUNT = 1
    }
}

fun artistHasMoreSongs(
    previousSize: Int,
    resultSize: Int,
    requestedLimit: Int,
    maxLimit: Int,
): Boolean = resultSize >= requestedLimit &&
    requestedLimit < maxLimit &&
    (previousSize == 0 || resultSize > previousSize)

// The same upload can come back twice with different metadata; lists key rows by source, so it must stay unique.
fun List<RemoteTrack>.dedupeArtistTracks(): List<RemoteTrack> =
    distinctBy { it.backend to it.sourceId }.distinctBy { track ->
        listOf(
            track.title.normalizedArtistTrackKey(),
            track.artist.orEmpty().normalizedArtistTrackKey(),
        )
    }

fun List<Song>.withoutCrossSpellingDuplicates(): List<Song> {
    val kept = ArrayList<Song>(size)
    val byTitle = HashMap<String, MutableList<Int>>()
    for (song in this) {
        val key = song.title.normalizedArtistTrackKey()
        val indexes = byTitle.getOrPut(key) { mutableListOf() }
        val twin = indexes.firstOrNull { kotlin.math.abs(kept[it].durationMs - song.durationMs) <= DUPLICATE_DURATION_MS }
        when {
            twin == null -> {
                indexes += kept.size
                kept += song
            }
            song.qualityScore() > kept[twin].qualityScore() -> kept[twin] = song
        }
    }
    return kept
}

private fun Song.qualityScore(): Long =
    (bitrate ?: 0).toLong() * 1_000_000L + (sampleRate ?: 0).toLong() * 10L + sizeBytes / 1_000_000L

private const val DUPLICATE_DURATION_MS = 2_500L

private fun String.normalizedArtistTrackKey(): String =
    lowercase().replace(NonAlphanumericRun, " ").trim()

private val NonAlphanumericRun = Regex("[^\\p{L}\\p{N}]+")
