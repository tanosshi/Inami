package com.tanos.inami.feature.shell.settings.equalizer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.autoeq.AutoEqDevice
import com.tanos.inami.data.autoeq.AutoEqRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AutoEqProfileRequest(val label: String, val text: String)

data class AutoEqUiState(
    val query: String = "",
    val detectedName: String? = null,
    val matches: List<AutoEqDevice> = emptyList(),
    val loadingIndex: Boolean = false,
    val applyingLabel: String? = null,
    val error: String? = null,
    val indexReady: Boolean = false,
    val applied: AutoEqProfileRequest? = null,
)

@HiltViewModel
class AutoEqViewModel @Inject constructor(
    private val repository: AutoEqRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AutoEqUiState())
    val state: StateFlow<AutoEqUiState> = _state.asStateFlow()

    private var index: List<AutoEqDevice> = emptyList()
    private var searchJob: Job? = null

    /** Opens on the connected output when Android reports a real product name, so searching is pre-filled. */
    fun open(detectedName: String?) {
        val detected = detectedName?.trim()?.takeIf { it.isNotBlank() && it.lowercase(Locale.US) !in GENERIC_ROUTES }
        val current = _state.value
        _state.value = current.copy(
            detectedName = detected,
            query = current.query.ifBlank { detected.orEmpty() },
            error = null,
            // A download that finished after the sheet closed must not fire on the next open.
            applied = null,
        )
        if (current.indexReady) {
            refreshMatches()
        } else {
            loadIndex()
        }
    }

    fun retry() {
        if (_state.value.indexReady) refreshMatches() else loadIndex()
    }

    fun setQuery(query: String) {
        _state.value = _state.value.copy(query = query)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            refreshMatches()
        }
    }

    fun apply(device: AutoEqDevice) {
        if (_state.value.applyingLabel != null) return
        _state.value = _state.value.copy(applyingLabel = device.label, error = null)
        viewModelScope.launch {
            try {
                val text = repository.profile(device)
                _state.value = _state.value.copy(applyingLabel = null, applied = AutoEqProfileRequest(device.label, text))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    applyingLabel = null,
                    error = error.message ?: "Couldn't download this AutoEq profile",
                )
            }
        }
    }

    fun consumeApplied() {
        _state.value = _state.value.copy(applied = null)
    }

    private fun loadIndex() {
        _state.value = _state.value.copy(loadingIndex = true, error = null)
        viewModelScope.launch {
            try {
                index = repository.devices()
                _state.value = _state.value.copy(loadingIndex = false, indexReady = true)
                refreshMatches()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    loadingIndex = false,
                    error = error.message ?: "Couldn't reach autoeq.app",
                )
            }
        }
    }

    private fun refreshMatches() {
        _state.value = _state.value.copy(matches = filter(_state.value.query))
    }

    private fun filter(query: String): List<AutoEqDevice> {
        if (index.isEmpty()) return emptyList()
        val tokens = query.trim().lowercase(Locale.US).split(' ').filter(String::isNotBlank)
        if (tokens.isEmpty()) return emptyList()
        val firstName = tokens.first()
        return index.asSequence()
            .filter { device -> tokens.all { it in device.normalized } }
            .map { device -> device to if (device.normalized.startsWith(firstName)) 0 else 1 }
            .sortedWith(compareBy({ it.second }, { it.first.label }))
            .take(MAX_MATCHES)
            .map { it.first }
            .toList()
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 140L
        const val MAX_MATCHES = 60

        val GENERIC_ROUTES = setOf(
            "device speaker",
            "bluetooth audio",
            "wired headphones",
            "usb audio",
            "audio output",
        )
    }
}
