package com.tanos.inami.feature.streaming.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val streamingRepository: StreamingRepository,
    private val musicRepository: MusicRepository,
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val resolvingIds = MutableStateFlow<Set<String>>(emptySet())
    private val message = MutableStateFlow<String?>(null)

    /** The debounced search phase, recomputed whenever the trimmed query changes. */
    private val phase: StateFlow<SearchPhase> = query
        .map { it.trim() }
        .debounce { q -> if (q.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()
        .flatMapLatest { q ->
            if (q.length < MIN_QUERY_LENGTH) {
                flowOf(SearchPhase.Idle)
            } else {
                streamingRepository.search(q).map { it.toPhase() }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SearchPhase.Idle)

    private val localResults: StateFlow<List<Song>> = query
        .map { it.trim() }
        .debounce { q -> if (q.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()
        .flatMapLatest { q ->
            when {
                q.isBlank() -> musicRepository.observeSongs(SortOrder.TITLE_ASC)
                    .map { songs -> songs.shuffled().take(IDLE_LIBRARY_RESULTS) }
                q.length < MIN_QUERY_LENGTH -> flowOf(emptyList())
                else -> musicRepository.search(q)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val searchState =
        combine(
            query,
            phase,
            resolvingIds,
            localResults,
            settingsRepository.observeSettings().map { it.legalDisclaimerAccepted },
        ) { q, ph, resolving, local, accepted ->
            SearchUiState(
                query = q,
                phase = ph,
                localResults = local,
                resolvingIds = resolving,
                disclaimerAccepted = accepted,
            )
        }

    val uiState: StateFlow<SearchUiState> =
        combine(searchState, message) { state, msg ->
            state.copy(message = msg)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = SearchUiState(),
        )

    fun onQueryChange(value: String) {
        query.value = value
    }

    fun clearQuery() {
        query.value = ""
    }

    fun acceptDisclaimer() {
        viewModelScope.launch { settingsRepository.setLegalDisclaimerAccepted(true) }
    }

    fun consumeMessage() {
        message.value = null
    }

    fun play(track: RemoteTrack) = resolveAndEnqueue(track, autoPlay = true)

    fun enqueue(track: RemoteTrack) = resolveAndEnqueue(track, autoPlay = false)

    fun playLocal(song: Song) {
        viewModelScope.launch {
            runCatching {
                playerController.setQueue(listOf(song.toSpec()), startIndex = 0)
                playerController.play()
            }.onFailure { error ->
                message.value = "Couldn't play \"${song.title}\": ${error.shortReason()}"
            }
        }
    }

    private fun resolveAndEnqueue(track: RemoteTrack, autoPlay: Boolean) {
        if (track.sourceId in resolvingIds.value) return
        resolvingIds.update { it + track.sourceId }
        viewModelScope.launch {
            try {
                when (val result = withTimeout(RESOLVE_TIMEOUT_MS) { streamingRepository.resolveToSpec(track) }) {
                    is InamiResult.Success -> {
                        val spec = result.data
                        if (autoPlay) {
                            playerController.setQueue(listOf(spec), startIndex = 0)
                            playerController.play()
                            message.value = "Streaming \"${track.title}\""
                        } else {
                            playerController.enqueueResolved(spec)
                            message.value = "Added \"${track.title}\" to queue"
                        }
                    }

                    is InamiResult.Error ->
                        message.value = "Couldn't resolve \"${track.title}\": ${result.throwable.shortReason()}"

                    InamiResult.Loading -> Unit
                }
            } catch (error: TimeoutCancellationException) {
                message.value = "Couldn't stream \"${track.title}\": resolution timed out"
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                message.value = "Couldn't stream \"${track.title}\": ${error.shortReason()}"
            } finally {
                resolvingIds.update { it - track.sourceId }
            }
        }
    }

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
    )

    private fun InamiResult<List<RemoteTrack>>.toPhase(): SearchPhase = when (this) {
        InamiResult.Loading -> SearchPhase.Loading
        is InamiResult.Success -> if (data.isEmpty()) SearchPhase.Empty else SearchPhase.Results(data)
        is InamiResult.Error -> SearchPhase.Error(throwable.shortReason())
    }

    private fun Throwable.shortReason(): String = message?.takeIf { it.isNotBlank() } ?: "unknown error"

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
        const val MIN_QUERY_LENGTH = 2
        const val IDLE_LIBRARY_RESULTS = 12
        const val STOP_TIMEOUT_MS = 5_000L
        const val RESOLVE_TIMEOUT_MS = 45_000L
    }
}
