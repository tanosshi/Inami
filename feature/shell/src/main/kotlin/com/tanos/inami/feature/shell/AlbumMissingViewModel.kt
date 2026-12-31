package com.tanos.inami.feature.shell

import com.tanos.inami.data.FeatureHealth
import com.tanos.inami.model.FeatureId
import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.OnlineLookup
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.toQueuedSpec
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.findRecording
import com.tanos.inami.data.settledSearch
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private val health: FeatureHealth,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val _state = MutableStateFlow(AlbumMissingUiState())
    val state: StateFlow<AlbumMissingUiState> = _state.asStateFlow()
    private var loadedKey: String? = null
    private var loadJob: Job? = null
    private var currentAlbum: String = ""
    private var lastRequest: Triple<String, String, List<String>>? = null

    init {
        viewModelScope.launch {
            settingsRepository.observeSettings()
                .map { !it.networking.looksUpByItself }
                .distinctUntilChanged()
                .drop(1)
                .collect { waits ->
                    if (waits) {
                        loadJob?.cancel()
                        loadedKey = null
                        _state.value = AlbumMissingUiState()
                    } else {
                        lastRequest?.let { (artist, album, owned) -> load(artist, album, owned) }
                    }
                }
        }
    }

    fun load(artist: String, album: String, ownedTitles: List<String>) {
        val key = listOf(artist, album, *ownedTitles.sorted().toTypedArray()).joinToString("\u0000")
        if (key == loadedKey && loadJob?.isActive == true) return
        loadJob?.cancel()
        lastRequest = Triple(artist, album, ownedTitles)
        currentAlbum = album
        loadJob = viewModelScope.launch {
            val settings = settingsRepository.observeSettings().first()
            if (!streamingRepository.isAvailable || !settings.findMissingAlbumSongs || !settings.networking.looksUpByItself) {
                loadedKey = null
                _state.value = AlbumMissingUiState()
                return@launch
            }
            if (key == loadedKey) return@launch
            loadedKey = key
            _state.value = AlbumMissingUiState(isLoading = true)
            val owned = ownedTitles.mapTo(hashSetOf()) { it.catalogKey() }
            val catalogTracks = try {
                streamingRepository.albumTracks(artist, album)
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

            val online = try {
                streamingRepository.settledSearch("$artist $album", limit = 30)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@launch
            }
            val matches = withContext(defaultDispatcher) {
                missing.mapNotNull { catalog ->
                    catalog.bestOf(online)?.let { catalog.title.catalogKey() to it.enrichedBy(catalog) }
                }.toMap()
            }
            _state.update { it.copy(streamMatches = matches) }
            matches.values.firstOrNull()?.let { first ->
                runCatching { streamingRepository.resolveToSpecForLater(first) }
            }
        }
    }

    fun play(track: CatalogTrack) {
        val known = state.value.streamMatches[track.title.catalogKey()]?.enrichedBy(track)
        val spec = known?.toQueuedSpec()
            ?: OnlineLookup.spec(track.title, track.artist, currentAlbum, durationMs = track.durationMs)
        playerController.setPendingStreamQueue(listOf(spec), startIndex = 0)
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
                if (!health.askFor(FeatureId.DOWNLOADS) { download(track) }) showMessage("Choose a download folder first")
                return@launchTrackAction
            }
            downloadRepository.enqueue(
                DownloadRequest(
                    track = remote,
                    format = settings.defaultDownloadFormat,
                    destTreeUri = treeUri,
                ),
            )
            showMessage("Queued")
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
                    showMessage("Couldn't find an online source for ${track.title}.")
                    return@launch
                }
                action(remote)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showMessage(error.userMessage ?: "Couldn't load ${track.title}.")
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
        val hit = streamingRepository.findRecording(track.title, track.artist, track.durationMs, queries) ?: return null
        val enriched = hit.enrichedBy(track)
        _state.update { it.copy(streamMatches = it.streamMatches + (key to enriched)) }
        return enriched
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
