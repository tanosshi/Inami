package com.tanos.inami.feature.shell.freshmix

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.focusedSearchTracks
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.FreshMixChoice
import com.tanos.inami.model.FreshMixPrompt
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import com.tanos.inami.playback.freshmix.FreshMixSeedPicker
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class FreshMixSuggestions(val songs: List<Song> = emptyList(), val loading: Boolean = true)

data class FreshMixSearchResults(
    val query: String = "",
    val library: List<Song> = emptyList(),
    val online: List<RemoteTrack> = emptyList(),
    val searchingOnline: Boolean = false,
    val onlineFailed: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class FreshMixPickerViewModel @Inject constructor(
    private val playerController: PlayerController,
    private val seedPicker: FreshMixSeedPicker,
    private val streaming: StreamingRepository,
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _suggestions = MutableStateFlow(FreshMixSuggestions())
    val suggestions: StateFlow<FreshMixSuggestions> = _suggestions.asStateFlow()
    private var suggestionsJob: Job? = null

    val prompt: StateFlow<FreshMixPrompt> = playerController.state
        .map { it.freshMixPrompt }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playerController.state.value.freshMixPrompt)

    val results: StateFlow<FreshMixSearchResults> = _query
        .map(String::trim)
        .distinctUntilChanged()
        .debounce { if (it.length < MIN_QUERY) 0L else SEARCH_DEBOUNCE_MS }
        .flatMapLatest { query -> if (query.length < MIN_QUERY) flowOf(FreshMixSearchResults()) else search(query) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FreshMixSearchResults())

    /** Called each time the picker opens, so it starts clean and its suggestions follow recent listening. */
    fun open() {
        _query.value = ""
        suggestionsJob?.cancel()
        suggestionsJob = viewModelScope.launch {
            if (_suggestions.value.songs.isEmpty()) _suggestions.value = FreshMixSuggestions(loading = true)
            val songs = try {
                seedPicker.suggestions(SUGGESTION_LIMIT)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Fresh mix suggestions failed", error)
                emptyList()
            }
            _suggestions.value = FreshMixSuggestions(songs, loading = false)
        }
    }

    fun onQueryChange(value: String) {
        _query.value = value
    }

    fun start(choice: FreshMixChoice) = playerController.startFreshMix(choice)

    fun cancel() = playerController.cancelFreshMix()

    fun dismiss() = playerController.dismissFreshMix()

    /** Library matches arrive first; online ones fill in per backend as each answers. */
    private fun search(query: String): Flow<FreshMixSearchResults> = flow {
        val library = runCatching { seedPicker.searchLibrary(query, LIBRARY_LIMIT) }.getOrDefault(emptyList())
        var current = FreshMixSearchResults(query, library, searchingOnline = true)
        emit(current)
        var answered = false
        withTimeoutOrNull(ONLINE_TIMEOUT_MS) {
            streaming.search(query, ONLINE_LIMIT).collect { result ->
                if (result !is InamiResult.Success) return@collect
                answered = true
                // Each answer is the whole ranked list so far; focus it like search so one song's copies take one row.
                val streamable = result.data.filter { it.backend != StreamSource.SOULSEEK }
                current = current.copy(online = focusedSearchTracks(query, streamable).take(ONLINE_LIMIT))
                emit(current)
            }
        }
        emit(current.copy(searchingOnline = false, onlineFailed = !answered))
    }.catch { error ->
        Log.w(TAG, "Fresh mix search failed", error)
        emit(FreshMixSearchResults(query, onlineFailed = true))
    }

    private companion object {
        const val TAG = "FreshMixPicker"
        const val MIN_QUERY = 2
        const val SEARCH_DEBOUNCE_MS = 350L
        const val ONLINE_TIMEOUT_MS = 15_000L
        const val SUGGESTION_LIMIT = 12
        const val LIBRARY_LIMIT = 4
        const val ONLINE_LIMIT = 8
    }
}
