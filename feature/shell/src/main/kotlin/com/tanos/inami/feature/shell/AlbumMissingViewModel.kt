package com.tanos.inami.feature.shell

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AlbumMissingUiState(
    val isLoading: Boolean = false,
    val tracks: List<CatalogTrack> = emptyList(),
    val streamMatches: Map<String, RemoteTrack> = emptyMap(),
    val resolvingTrackKeys: Set<String> = emptySet(),
    val message: String? = null,
)

@HiltViewModel
class AlbumMissingViewModel @Inject constructor(
    private val streamingRepository: StreamingRepository,
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
    private val downloadRepository: DownloadRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AlbumMissingUiState())
    val state: StateFlow<AlbumMissingUiState> = _state.asStateFlow()
    private var loadedKey: String? = null
    private var loadJob: Job? = null
    private var currentAlbum: String = ""

    fun load(artist: String, album: String, ownedTitles: List<String>) {
        val key = listOf(artist, album, *ownedTitles.sorted().toTypedArray()).joinToString("\u0000")
        if (key == loadedKey && loadJob?.isActive == true) return
        loadJob?.cancel()
        currentAlbum = album
        loadJob = viewModelScope.launch {
            val settings = settingsRepository.observeSettings().first()
            if (!settings.findMissingAlbumSongs || settings.networking.offlineMode) {
                loadedKey = null
                _state.value = AlbumMissingUiState()
                return@launch
            }
            if (key == loadedKey) return@launch
            loadedKey = key
            _state.value = AlbumMissingUiState(isLoading = true)
            val owned = ownedTitles.mapTo(hashSetOf()) { it.catalogKey() }
            val catalogTracks = try {
                streamingRepository.albumTracks(artist, album).ifEmpty {
                    delay(350)
                    streamingRepository.albumTracks(artist, album)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (loadedKey == key) {
                    loadedKey = null
                    _state.value = AlbumMissingUiState()
                }
                return@launch
            }
            val missing = catalogTracks
                .filterNot { it.title.catalogKey() in owned }
                .distinctBy { it.title.catalogKey() }
            _state.value = AlbumMissingUiState(isLoading = false, tracks = missing)
            if (catalogTracks.isEmpty()) loadedKey = null
            if (missing.isEmpty()) return@launch

            val onlineResult = try {
                streamingRepository.search("$artist $album", limit = 30)
                    .first { it !is InamiResult.Loading }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@launch
            }
            val online = when (onlineResult) {
                is InamiResult.Success -> onlineResult.data
                is InamiResult.Error, InamiResult.Loading -> emptyList()
            }
            val matches = missing.mapNotNull { catalog ->
                catalog.bestOf(online)?.let { catalog.title.catalogKey() to it.enrichedBy(catalog) }
            }.toMap()
            _state.update { it.copy(streamMatches = matches) }
            matches.values.firstOrNull()?.let { first ->
                runCatching { streamingRepository.resolveToSpec(first) }
            }
        }
    }

    fun play(track: CatalogTrack) {
        launchTrackAction(track) { remote ->
            val spec = resolvedSpec(track, remote) ?: return@launchTrackAction
            playerController.setQueue(listOf(spec), startIndex = 0)
            playerController.play()
        }
    }

    fun playNext(track: CatalogTrack) {
        launchTrackAction(track) { remote ->
            resolvedSpec(track, remote)?.let(playerController::playNext)
        }
    }

    fun download(track: CatalogTrack) {
        launchTrackAction(track) { remote ->
            val settings = settingsRepository.observeSettings().first()
            val treeUri = settings.downloadTreeUri?.takeIf(String::isNotBlank)
            if (treeUri == null) {
                showMessage("Pick a downloads folder in Settings > Downloads first.")
                return@launchTrackAction
            }
            downloadRepository.enqueue(
                DownloadRequest(
                    track = remote,
                    format = settings.defaultDownloadFormat,
                    destTreeUri = treeUri,
                ),
            )
            showMessage("Download queued.")
        }
    }

    fun showProperties(track: CatalogTrack, onReady: (RemoteTrack) -> Unit) {
        launchTrackAction(track) { onReady(it) }
    }

    fun share(track: CatalogTrack, onReady: (String) -> Unit) {
        launchTrackAction(track) { onReady(it.sourceUrl) }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun launchTrackAction(
        track: CatalogTrack,
        action: suspend (RemoteTrack) -> Unit,
    ) {
        val stateKey = track.title
        if (stateKey in state.value.resolvingTrackKeys) return
        viewModelScope.launch {
            _state.update { it.copy(resolvingTrackKeys = it.resolvingTrackKeys + stateKey) }
            try {
                val remote = resolveRemote(track)
                if (remote == null) {
                    showMessage("Could not find an online source for ${track.title}.")
                    return@launch
                }
                action(remote)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showMessage(error.userMessage ?: "Could not load ${track.title}.")
            } finally {
                _state.update { it.copy(resolvingTrackKeys = it.resolvingTrackKeys - stateKey) }
            }
        }
    }

    /**
     * Searches until an upload of the same recording turns up. Never falls back to "whatever came
     * first": that is how sped-up or remixed uploads ended up playing under the album's clean title.
     */
    private suspend fun resolveRemote(track: CatalogTrack): RemoteTrack? {
        val key = track.title.catalogKey()
        state.value.streamMatches[key]?.let { return it.enrichedBy(track) }
        val queries = listOf(
            "${track.artist} ${track.title}",
            "${track.artist} ${track.title} official audio",
            "${track.title} ${track.artist} $currentAlbum",
        )
        for (query in queries) {
            val result = streamingRepository.search(query, limit = 12).first { it !is InamiResult.Loading }
            val hits = when (result) {
                is InamiResult.Success -> result.data
                is InamiResult.Error, InamiResult.Loading -> emptyList()
            }
            val hit = track.bestOf(hits) ?: continue
            val enriched = hit.enrichedBy(track)
            _state.update { it.copy(streamMatches = it.streamMatches + (key to enriched)) }
            return enriched
        }
        return null
    }

    private fun CatalogTrack.bestOf(candidates: List<RemoteTrack>): RemoteTrack? = TrackMatching.best(
        targetTitle = title,
        targetArtist = artist,
        targetDurationMs = durationMs,
        candidates = candidates,
        title = { it.title },
        artist = { it.artist },
        durationMs = { it.durationMs },
    )

    private suspend fun resolvedSpec(track: CatalogTrack, remote: RemoteTrack): MediaItemSpec? {
        val result = streamingRepository.resolveToSpec(remote)
        val spec = (result as? InamiResult.Success)?.data ?: return null
        return spec.copy(
            title = track.title,
            artist = track.artist,
            artworkUri = remote.thumbnailUrl ?: spec.artworkUri,
        )
    }

    private fun RemoteTrack.enrichedBy(track: CatalogTrack): RemoteTrack = copy(
        title = track.title,
        artist = track.artist,
        album = currentAlbum.takeIf(String::isNotBlank) ?: album,
    )

    private fun showMessage(message: String) {
        _state.update { it.copy(message = message) }
    }

    private fun String.catalogKey(): String = lowercase()
        .replace(Regex("[\\(\\[\\{].*?[\\)\\]\\}]"), " ")
        .replace(Regex("\\b(remaster(ed)?|deluxe|bonus|version|edit|explicit)\\b"), " ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
}
