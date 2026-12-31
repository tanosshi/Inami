package com.tanos.inami.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ProfiledDiagnosticsViewModel : ViewModel() {
    private val _state = MutableStateFlow(ProfiledDiagnostics.snapshotNow())
    val state: StateFlow<ProfiledSnapshot> = _state.asStateFlow()

    private var poller: Job? = null

    fun resume() {
        if (poller != null) return
        poller = viewModelScope.launch(Dispatchers.Default) {
            while (isActive) {
                ProfiledDiagnostics.refresh()
                _state.value = ProfiledDiagnostics.snapshotNow()
                delay(1_000)
            }
        }
    }

    fun pause() {
        poller?.cancel()
        poller = null
    }

    fun start() = ProfiledDiagnostics.start()

    fun stop() = ProfiledDiagnostics.stop()

    fun startNewSession() = ProfiledDiagnostics.startNewSession()

    fun clear() = ProfiledDiagnostics.clear()

    fun deleteBug(id: Long) = ProfiledDiagnostics.deleteBug(id)

    fun export() = ProfiledDiagnostics.export()

    fun setVerbosity(verbosity: DiagnosticVerbosity) = ProfiledDiagnostics.setVerbosity(verbosity)

    fun setCategory(category: DiagnosticCategory, enabled: Boolean) =
        ProfiledDiagnostics.setCategory(category, enabled)

    fun setBudget(bytes: Long) = ProfiledDiagnostics.setBudget(bytes)

    override fun onCleared() {
        pause()
        super.onCleared()
    }
}
