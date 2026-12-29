package com.tanos.inami.feature.shell.settings

import kotlinx.coroutines.CancellationException
import android.util.Log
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

    fun reset(onResult: (erased: Boolean) -> Unit) {
        viewModelScope.launch {
            val erased = try {
                repository.reset()
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "The stats couldn't be erased", error)
                false
            }
            refresh()
            onResult(erased)
        }
    }

    fun pageOpened(name: String) = repository.record("pageOpen", name)

    fun artistViewed(id: String) = repository.record("artistView", id)

    fun playlistOpened(id: String) = repository.record("playlistOpen", id)

    /** Tabs only passed through while swiping across the bar are not time spent on them. */
    fun tabTime(name: String, ms: Long) {
        if (ms >= MIN_TAB_VISIT_MS) repository.recordDuration("tabMs", name, ms)
    }

    private companion object {
        const val TAG = "Telemetry"
        const val MIN_TAB_VISIT_MS = 1_000L
    }
}
