package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.TelemetryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TelemetryViewModel @Inject constructor(
    private val repository: TelemetryRepository,
) : ViewModel() {

    private val _report = MutableStateFlow("Loading…")
    val report: StateFlow<String> = _report.asStateFlow()

    fun refresh() {
        viewModelScope.launch { _report.value = runCatching { repository.rawReport() }.getOrDefault("Failed to load") }
    }

    fun reset() {
        viewModelScope.launch {
            runCatching { repository.reset() }
            refresh()
        }
    }

    fun pageOpened(name: String) = repository.record("pageOpen", name)

    fun artistViewed(id: String) = repository.record("artistView", id)

    fun playlistOpened(id: String) = repository.record("playlistOpen", id)

    fun tabTime(name: String, ms: Long) = repository.recordDuration("tabMs", name, ms)
}
