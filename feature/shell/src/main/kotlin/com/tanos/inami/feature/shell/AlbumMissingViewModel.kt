package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.CatalogTrack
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
)

@HiltViewModel
class AlbumMissingViewModel @Inject constructor(
    private val streamingRepository: StreamingRepository,
    private val playerController: PlayerController,
    private val settingsRepository: com.tanos.inami.data.SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AlbumMissingUiState())
    val state: StateFlow<AlbumMissingUiState> = _state.asStateFlow()
    private var loadedKey: String? = null
    private var loadJob: Job? = null

    fun load(artist: String, album: String, ownedTitles: List<String>) {
        val key = listOf(artist, album, *ownedTitles.sorted().toTypedArray()).joinToString("\u0000")
        if (key == loadedKey) return
        loadJob?.cancel()
        loadedKey = key
        loadJob = viewModelScope.launch {
            if (!settingsRepository.observeSettings().first().findMissingAlbumSongs) {
                loadedKey = null
                _state.value = AlbumMissingUiState()
                return@launch
            }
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
                val keyTitle = catalog.title.catalogKey()
                online.firstOrNull { candidate ->
                    val candidateTitle = candidate.title.catalogKey()
                    candidateTitle.contains(keyTitle) || keyTitle.contains(candidateTitle)
                }?.let { keyTitle to it }
            }.toMap()
            _state.update { it.copy(streamMatches = matches) }
            matches.values.firstOrNull()?.let { first ->
                runCatching { streamingRepository.resolveToSpec(first) }
            }
        }
    }

    fun play(track: CatalogTrack) {
        viewModelScope.launch {
            val cachedMatch = state.value.streamMatches[track.title.catalogKey()]
            if (cachedMatch != null) {
                playRemote(cachedMatch)
                return@launch
            }
            val result = streamingRepository.search("${track.artist} ${track.title}", limit = 5)
                .first { it !is InamiResult.Loading }
            val hits = when (result) {
                is InamiResult.Success -> result.data
                is InamiResult.Error, InamiResult.Loading -> emptyList()
            }
            val hit = hits.firstOrNull { candidate ->
                candidate.title.catalogKey().contains(track.title.catalogKey())
            } ?: hits.firstOrNull()
                ?: return@launch
            playRemote(hit)
        }
    }

    private suspend fun playRemote(track: RemoteTrack) {
        val resolved = streamingRepository.resolveToSpec(track) as? InamiResult.Success ?: return
        playerController.setQueue(listOf(resolved.data), startIndex = 0)
        playerController.play()
    }

    private fun String.catalogKey(): String = lowercase()
        .replace(Regex("[\\(\\[\\{].*?[\\)\\]\\}]"), " ")
        .replace(Regex("\\b(remaster(ed)?|deluxe|bonus|version|edit|explicit)\\b"), " ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
}
