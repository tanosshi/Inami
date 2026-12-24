package com.tanos.inami.feature.shell

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.collapseTrackVersions
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository

import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.coroutineScope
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
    /** The artist and page size whose search finished, so an artist with no online songs is not searched again. */
    private var completedLoad: Pair<String, Int>? = null
    private var requestedLimit: Int = ONLINE_SONG_LIMIT
    private var artistScreensWereDisabled = false
    private val enrichments = HashMap<String, Deferred<RemoteTrack?>>()

    init {
        viewModelScope.launch {
            settingsRepository.observeSettings().collectLatest { settings ->
                val networkEnabled = !settings.networking.isOffline
                val onlineSongsEnabled = networkEnabled && settings.hasPlayableOnlineSource
                val artistScreensEnabled = onlineSongsEnabled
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
                    completedLoad = null
                    searchJob?.cancel()
                    cancelEnrichments()
                    prefetchJob?.cancel()
                }
                if (!artistScreensEnabled) {
                    canonicalNameJob?.cancel()
                    artistImageJob?.cancel()
                } else if (artistScreensWereDisabled) {
                    val current = _state.value
                    if (current.displayName == null || current.imageUrl == null) loadedArtist?.let(::loadArtistExtras)
                }
                artistScreensWereDisabled = !artistScreensEnabled
            }
        }
    }

    private fun loadArtistExtras(name: String) {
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

    fun load(artistName: String, limit: Int = ONLINE_SONG_LIMIT) {
        val name = artistName.trim()
        if (name.isBlank()) return
        val normalizedLimit = limit.coerceIn(1, MAX_ONLINE_SONG_LIMIT)
        val artistChanged = loadedArtist != name
        val limitChanged = requestedLimit != normalizedLimit
        if (!artistChanged && !limitChanged && (state.value.isLoading || completedLoad == name to normalizedLimit)) return
        loadedArtist = name
        requestedLimit = normalizedLimit
        if (artistChanged) {
            pendingPlayShuffle = null
            cancelEnrichments()
            prefetchJob?.cancel()
            _state.update {
                it.copy(displayName = null, imageUrl = null, songs = emptyList(), hasMoreSongs = true)
            }
            loadArtistExtras(name)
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
                        val page = matched.take(normalizedLimit)
                        val lookups = startEnrichments(page)
                        val songs = page.map { track -> lookups[track.sourceId].finishedOr(track) }.dedupeArtistTracks()
                        val previousSize = state.value.songs.size
                        val hasMore = (matched.size > normalizedLimit && normalizedLimit < MAX_ONLINE_SONG_LIMIT) || artistHasMoreSongs(
                            previousSize = previousSize,
                            resultSize = songs.size,
                            requestedLimit = normalizedLimit,
                            maxLimit = MAX_ONLINE_SONG_LIMIT,
                        )
                        prefetchStreams(songs)
                        completedLoad = name to normalizedLimit
                        _state.update {
                            it.copy(isLoading = false, songs = songs, hasMoreSongs = hasMore)
                        }
                        pendingPlayShuffle?.let { shuffle ->
                            pendingPlayShuffle = null
                            if (songs.isNotEmpty()) playAll(emptyList(), shuffle)
                        }
                        metadataJob?.cancel()
                        metadataJob = viewModelScope.launch {
                            applyEnrichments(page, lookups)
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

    /** Searches again even though the last search finished, for a page that came back empty or failed. */
    fun searchAgain() {
        val name = loadedArtist ?: return
        completedLoad = null
        streamingRepository.invalidateSearch(name)
        if (!state.value.isLoading) load(name, requestedLimit)
    }

    /** Plays [track] and queues the rest of [queue], the list it was picked from. */
    fun play(track: RemoteTrack, queue: List<RemoteTrack> = state.value.songs) {
        queueJob?.cancel()
        if (track.backend == StreamSource.SOULSEEK) {
            queueJob = viewModelScope.launch {
                try { playSoulseek(track, queue) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { _state.update { it.copy(message = error.userMessage) } }
            }
            return
        }
        val tracks = queue.filter { it.backend != StreamSource.SOULSEEK }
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
            state.value.songs.firstOrNull { it.backend == StreamSource.SOULSEEK }?.let { play(it) }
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

    protected fun showMessage(text: String) = _state.update { it.copy(message = text) }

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
        when (val result = streamingRepository.resolveToSpecForLater(track)) {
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
            metadataPolished = namedByCatalog,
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
     * Songs show with the local cleanup at once and take the enricher's names as lookups finish. Lookups queue behind
     * rate-limited sources such as MusicBrainz, so ones for songs that left the page are cancelled to keep that queue
     * free for the songs on screen and for other screens.
     */
    private suspend fun startEnrichments(page: List<RemoteTrack>): Map<String, Deferred<RemoteTrack?>> {
        val enrich = settingsRepository.observeSettings().first().enricherBehavior
            .allows(com.tanos.inami.model.EnrichmentContext.ARTIST_PAGES)
        if (!enrich) {
            cancelEnrichments()
            return emptyMap()
        }
        val wanted = page.mapTo(HashSet()) { it.sourceId }
        enrichments.entries.removeAll { (id, lookup) ->
            val stale = id !in wanted
            if (stale && !lookup.isCompleted) lookup.cancel()
            stale
        }
        return page.associate { track ->
            track.sourceId to enrichments.getOrPut(track.sourceId) {
                viewModelScope.async {
                    runCatching { streamingRepository.cleanTrackMetadata(track) }.getOrNull()
                }
            }
        }
    }

    private fun cancelEnrichments() {
        metadataJob?.cancel()
        enrichments.values.forEach { it.cancel() }
        enrichments.clear()
    }

    override fun onCleared() {
        super.onCleared()
        cancelEnrichments()
    }

    private suspend fun applyEnrichments(page: List<RemoteTrack>, lookups: Map<String, Deferred<RemoteTrack?>>) =
        coroutineScope {
            page.forEach { track ->
                val lookup = lookups[track.sourceId]?.takeUnless { it.isCompleted } ?: return@forEach
                launch {
                    val cleaned = lookup.await() ?: return@launch
                    _state.update { state ->
                        state.copy(songs = state.songs.map { if (it.sourceId == cleaned.sourceId) cleaned else it }.dedupeArtistTracks())
                    }
                }
            }
        }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun Deferred<RemoteTrack?>?.finishedOr(track: RemoteTrack): RemoteTrack =
        this?.takeIf { it.isCompleted && !it.isCancelled }?.getCompleted()
            ?: streamingRepository.normalizeTrackMetadata(track)

    private fun prefetchStreams(songs: List<RemoteTrack>) {
        if (playerResolvesPending) return
        prefetchJob?.cancel()
        val targets = songs.filter { it.backend != StreamSource.SOULSEEK }.take(PRERESOLVE_COUNT)
        if (targets.isEmpty()) return
        prefetchJob = viewModelScope.launch {
            targets.forEach { track ->
                launch { runCatching { streamingRepository.resolveToSpecForLater(track) } }
            }
        }
    }

    /** Guards network lookups so a fully-local artist page never makes online requests. */
    private suspend fun anyOnlineProviderEnabled(): Boolean =
        settingsRepository.observeSettings().first().let { !it.networking.isOffline && it.hasPlayableOnlineSource }

    private fun RemoteTrack.matchesArtist(expected: String): Boolean =
        artistCreditMatches(artist.orEmpty().normalizedArtist(), expected)

    private fun String.normalizedArtist(): String = lowercase()
        .replace(NonAlphanumericRun, " ")
        .trim()

    private companion object {
        const val ONLINE_SONG_LIMIT = 10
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
// Reuploads and video/topic copies of one song version fold the way search groups them; live takes and remixes stay.
fun List<RemoteTrack>.dedupeArtistTracks(): List<RemoteTrack> =
    distinctBy { it.backend to it.sourceId }.distinctBy { track ->
        listOf(
            track.title.normalizedArtistTrackKey(),
            track.artist.orEmpty().normalizedArtistTrackKey(),
        )
    }.let(::collapseTrackVersions)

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
private const val MIN_CHANNEL_PREFIX = 6

/**
 * Whether a normalized upload credit names the normalized artist. Spacing is ignored ("shinsei kamatte chan" is
 * "shinsei kamattechan"); otherwise one must hold the other as whole words ("ado feat x", "ado topic"), so "ado"
 * never matches "tornado".
 */
internal fun artistCreditMatches(actual: String, expected: String): Boolean {
    if (actual.isBlank() || expected.isBlank()) return false
    val compactActual = actual.replace(" ", "")
    val compactExpected = expected.replace(" ", "")
    if (compactActual == compactExpected) return true
    // Channel credits run words together: "shinseikamattechanofficial". Long names only, so "ado" stays strict.
    if (compactExpected.length >= MIN_CHANNEL_PREFIX && compactActual.startsWith(compactExpected)) return true
    return " $actual ".contains(" $expected ") || " $expected ".contains(" $actual ")
}
