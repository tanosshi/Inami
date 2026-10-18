package com.tanos.inami.feature.shell.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.LastFmHistorySummary
import com.tanos.inami.data.MusicMercyRepository
import com.tanos.inami.data.MusicMercySelection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MusicMercyViewModel @Inject constructor(
    private val historyRepository: LastFmHistoryRepository,
    private val mercyRepository: MusicMercyRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(MusicMercyUiState())
    val uiState: StateFlow<MusicMercyUiState> = _uiState.asStateFlow()

    private var username: String? = null
    private var connected: Boolean = false

    init {
        viewModelScope.launch {
            // New scrobbles arriving in a complete history wait for a manual refresh instead of reloading the picks.
            historyRepository.importState
                .distinctUntilChanged { old, new -> old is LastFmHistoryImportState.Completed && new is LastFmHistoryImportState.Completed }
                .drop(1)
                .collect { refresh() }
        }
    }

    fun load(username: String?, connected: Boolean) {
        val normalized = username?.trim()?.takeIf(String::isNotEmpty)
        if (this.username == normalized && this.connected == connected && _uiState.value.status != MusicMercyStatus.Loading) return
        this.username = normalized
        this.connected = connected
        refresh()
    }

    fun refresh() {
        val account = username
        if (!connected || account == null) {
            _uiState.value = MusicMercyUiState(status = MusicMercyStatus.LastFmNotConnected)
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(status = MusicMercyStatus.Loading, message = null)
            _uiState.value = runCatching { loadState(account) }
                .getOrElse { error ->
                    MusicMercyUiState(
                        status = MusicMercyStatus.Error,
                        message = error.message ?: "Music Mercy could not be calculated.",
                    )
                }
        }
    }

    fun gamble() = updateSelection { account -> mercyRepository.gamble(account) }

    fun dismiss(trackKey: String) = mutateSelection { account ->
        mercyRepository.dismiss(
            username = account,
            trackKey = trackKey,
            untilEpochSec = System.currentTimeMillis() / 1_000L + DISMISS_SECONDS,
        )
    }

    fun hide(trackKey: String) = mutateSelection { account -> mercyRepository.block(account, trackKey) }

    fun rebuild() = mutateSelection { account -> mercyRepository.rebuild(account) }

    fun repair() {
        val account = username ?: return
        viewModelScope.launch {
            runCatching { historyRepository.repairMissingData(account) }
                .onFailure { _uiState.value = _uiState.value.copy(status = MusicMercyStatus.Error, message = it.message) }
        }
    }

    private suspend fun loadState(account: String): MusicMercyUiState {
        val summary = historyRepository.getSummary(account)
            ?: return MusicMercyUiState(status = MusicMercyStatus.HistoryNotDownloaded)
        val importState = summary.state
        return when (importState) {
            LastFmHistoryImportState.NotDownloaded -> MusicMercyUiState(MusicMercyStatus.HistoryNotDownloaded, summary)
            is LastFmHistoryImportState.Preparing,
            is LastFmHistoryImportState.WaitingForNetwork,
            is LastFmHistoryImportState.Downloading,
            is LastFmHistoryImportState.Retrying -> MusicMercyUiState(MusicMercyStatus.ImportInProgress, summary)
            is LastFmHistoryImportState.Paused -> MusicMercyUiState(MusicMercyStatus.ImportPaused, summary)
            is LastFmHistoryImportState.Building -> MusicMercyUiState(MusicMercyStatus.Building, summary)
            is LastFmHistoryImportState.Partial -> MusicMercyUiState(MusicMercyStatus.RepairNeeded, summary)
            is LastFmHistoryImportState.Failed -> MusicMercyUiState(
                status = MusicMercyStatus.Error,
                summary = summary,
                message = "History import failed: ${importState.failure.name.lowercase().replace('_', ' ')}",
            )
            is LastFmHistoryImportState.Completed -> selectionState(summary, mercyRepository.dailySelection(account))
        }
    }

    private fun selectionState(summary: LastFmHistorySummary?, selection: MusicMercySelection) = MusicMercyUiState(
        status = if (selection.results.isEmpty()) MusicMercyStatus.NotEnoughHistory else MusicMercyStatus.Ready,
        summary = summary,
        selection = selection,
    )

    private fun updateSelection(block: suspend (String) -> MusicMercySelection) {
        val account = username ?: return
        viewModelScope.launch {
            _uiState.value = runCatching { selectionState(_uiState.value.summary, block(account)) }
                .getOrElse { _uiState.value.copy(status = MusicMercyStatus.Error, message = it.message) }
        }
    }

    private fun mutateSelection(block: suspend (String) -> Unit) {
        val account = username ?: return
        viewModelScope.launch {
            runCatching { block(account) }
                .onSuccess { _uiState.value = loadState(account) }
                .onFailure { _uiState.value = _uiState.value.copy(status = MusicMercyStatus.Error, message = it.message) }
        }
    }

    private companion object {
        const val DISMISS_SECONDS = 30L * 24L * 60L * 60L
    }
}

enum class MusicMercyStatus {
    Loading,
    LastFmNotConnected,
    HistoryNotDownloaded,
    ImportInProgress,
    ImportPaused,
    Building,
    Ready,
    NotEnoughHistory,
    RepairNeeded,
    Error,
}

data class MusicMercyUiState(
    val status: MusicMercyStatus = MusicMercyStatus.Loading,
    val summary: LastFmHistorySummary? = null,
    val selection: MusicMercySelection? = null,
    val message: String? = null,
)
