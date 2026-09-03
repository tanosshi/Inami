package com.tanos.inami.feature.shell

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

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

@HiltViewModel
class ArtistDetailViewModel @Inject constructor(
    private val streamingRepository: StreamingRepository,
    private val settingsRepository: SettingsRepository,
    private val playerController: PlayerController,
    private val soulseekController: SoulseekDownloadController,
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
                    (settings.streamingEnabled || settings.soulseekSearchEnabled)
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
                when (result) {
                    InamiResult.Loading -> _state.update { it.copy(isLoading = true, message = null) }
                    is InamiResult.Success -> {
                        val songs = result.data
                            .filter { track -> track.matchesArtist(name) }
                            .dedupeArtistTracks()
                        val previousSize = state.value.songs.size
                        val hasMore = artistHasMoreSongs(
                            previousSize = previousSize,
                            resultSize = songs.size,
                            requestedLimit = normalizedLimit,
                            maxLimit = MAX_ONLINE_SONG_LIMIT,
                        )
                        enrichMetadata(songs)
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
        if (track.sourceId in state.value.resolvingIds) return
        _state.update { it.copy(resolvingIds = it.resolvingIds + track.sourceId, message = null) }
        viewModelScope.launch {
            try {
                if (track.backend == StreamSource.SOULSEEK) {
                    val item = track.soulseekItem ?: error("Missing Soulseek result details")
                    soulseekController.streamItem(item, track.title, track.artist)
                } else {
                    val queueSongs = state.value.songs.filter { it.backend != StreamSource.SOULSEEK }
                    val startIndex = queueSongs.indexOfFirst { it.sourceId == track.sourceId }
                    
                    if (startIndex != -1) {
                        // Queue ALL songs from the artist page
                        val specs = queueSongs.map { it.toPendingStreamSpec() }
                        playerController.setPendingStreamQueue(specs, startIndex)
                        
                        when (val result = streamingRepository.resolveToSpec(track)) {
                            is InamiResult.Success -> {
                                playerController.replaceCurrentIfStream(track.sourceId, result.data)
                            }
                            is InamiResult.Error -> throw result.throwable
                            InamiResult.Loading -> Unit
                        }
                    } else {
                        // Just play the one song
                        when (val result = streamingRepository.resolveToSpec(track)) {
                            is InamiResult.Success -> {
                                playerController.setQueue(listOf(result.data), startIndex = 0)
                                playerController.play()
                            }
                            is InamiResult.Error -> throw result.throwable
                            InamiResult.Loading -> Unit
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(message = error.userMessage ?: "Could not play this song") }
            } finally {
                _state.update { it.copy(resolvingIds = it.resolvingIds - track.sourceId) }
            }
        }
    }

    fun playAll(localSongs: List<Song>, shuffle: Boolean = false) {
        if (localSongs.isEmpty() && state.value.songs.isEmpty() && state.value.isLoading) {
            pendingPlayShuffle = shuffle
            return
        }
        queueJob?.cancel()
        queueJob = viewModelScope.launch {
            val local = if (shuffle) localSongs.shuffled() else localSongs
            val remote = state.value.songs
                .filter { it.backend != StreamSource.SOULSEEK }
                .let { if (shuffle) it.shuffled() else it }

            if (local.isNotEmpty()) {
                playerController.setQueue(local.map { it.toSpec() }, startIndex = 0)
                playerController.play()
                for (track in remote) resolveAndEnqueue(track)
                return@launch
            }

            val first = remote.firstOrNull()
            if (first == null) {
                state.value.songs.firstOrNull { it.backend == StreamSource.SOULSEEK }?.let(::play)
                return@launch
            }
            when (val result = streamingRepository.resolveToSpec(first)) {
                is InamiResult.Success -> {
                    playerController.setQueue(listOf(result.data), startIndex = 0)
                    playerController.play()
                }
                is InamiResult.Error -> {
                    _state.update { it.copy(message = result.throwable.userMessage ?: "Could not play this artist") }
                    return@launch
                }
                InamiResult.Loading -> return@launch
            }
            for (track in remote.drop(1)) resolveAndEnqueue(track)
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    private suspend fun resolveAndEnqueue(track: RemoteTrack) {
        when (val result = streamingRepository.resolveToSpec(track)) {
            is InamiResult.Success -> playerController.enqueueResolved(result.data)
            is InamiResult.Error, InamiResult.Loading -> Unit
        }
    }

    private fun RemoteTrack.toPendingStreamSpec(): MediaItemSpec =
        MediaItemSpec(
            id = sourceId,
            uri = sourceUrl,
            title = title,
            artist = artist ?: "Unknown Artist",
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

    private fun enrichMetadata(songs: List<RemoteTrack>) {
        metadataJob?.cancel()
        metadataJob = viewModelScope.launch {
            val cleaned = coroutineScope {
                songs.map { track ->
                    async(METADATA_DISPATCHER) {
                        runCatching { streamingRepository.cleanTrackMetadata(track) }.getOrDefault(track)
                    }
                }.awaitAll()
            }.dedupeArtistTracks()
            _state.update { current ->
                if (current.songs.map(RemoteTrack::sourceId) == songs.map(RemoteTrack::sourceId)) {
                    current.copy(songs = cleaned)
                } else {
                    current
                }
            }
        }
    }

    private fun prefetchStreams(songs: List<RemoteTrack>) {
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
                (it.streamingEnabled || it.soulseekSearchEnabled || it.deezerArtistSearchEnabled)
        }

    private fun RemoteTrack.matchesArtist(name: String): Boolean {
        val expected = name.normalizedArtist()
        val actual = artist.orEmpty().normalizedArtist()
        return actual.isNotBlank() &&
            (actual == expected || actual.contains(expected) || expected.contains(actual))
    }

    private fun String.normalizedArtist(): String = lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

    private companion object {
        const val ONLINE_SONG_LIMIT = ARTIST_PAGE_SIZE
        const val MAX_ONLINE_SONG_LIMIT = 50
        const val PRERESOLVE_COUNT = 1
        val METADATA_DISPATCHER = kotlinx.coroutines.Dispatchers.IO.limitedParallelism(2)
    }
}

internal fun artistHasMoreSongs(
    previousSize: Int,
    resultSize: Int,
    requestedLimit: Int,
    maxLimit: Int,
): Boolean = resultSize >= requestedLimit &&
    requestedLimit < maxLimit &&
    (previousSize == 0 || resultSize > previousSize)

internal fun List<RemoteTrack>.dedupeArtistTracks(): List<RemoteTrack> =
    distinctBy { track ->
        listOf(
            track.title.normalizedArtistTrackKey(),
            track.artist.orEmpty().normalizedArtistTrackKey(),
        )
    }

private fun String.normalizedArtistTrackKey(): String =
    lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
