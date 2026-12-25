package com.tanos.inami.feature.shell.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.LastFmImportEstimate
import com.tanos.inami.data.LastFmImportNetworkPolicy
import com.tanos.inami.network.lastfm.LASTFM_PRO_REQUIRED
import com.tanos.inami.network.lastfm.LastFmApiException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class LastFmHistorySettingsViewModel @Inject constructor(
    private val repository: LastFmHistoryRepository,
    @ApplicationContext context: Context,
) : ViewModel() {
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
    private val _uiState = MutableStateFlow(LastFmHistorySettingsUiState())
    val uiState: StateFlow<LastFmHistorySettingsUiState> = _uiState.asStateFlow()
    private var loadedUsername: String? = null

    init {
        viewModelScope.launch {
            repository.importState.collect { importState ->
                _uiState.update { it.copy(importState = importState) }
            }
        }
    }

    fun load(username: String?) {
        val normalized = username?.trim()?.takeIf(String::isNotEmpty) ?: return
        if (loadedUsername.equals(normalized, ignoreCase = true)) return
        loadedUsername = normalized
        viewModelScope.launch {
            runCatching { repository.getSummary(normalized) }
                .onFailure { showError("Saved Last.fm history could not be loaded.") }
        }
    }

    fun prepare(username: String) {
        if (_uiState.value.preparing) return
        viewModelScope.launch {
            _uiState.update { it.copy(preparing = true, errorMessage = null) }
            runCatching {
                val estimate = repository.prepareFullImport(username)
                val connection = currentConnection()
                _uiState.update {
                    it.copy(
                        preparing = false,
                        estimate = estimate,
                        connectionLabel = connection.label,
                        metered = connection.metered,
                        confirmationVisible = true,
                    )
                }
            }.onFailure { error ->
                // The card itself says when the key lacks Last.fm Pro.
                val message = "Last.fm history could not be prepared. Check your connection and retry."
                    .takeIf { (error as? LastFmApiException)?.code != LASTFM_PRO_REQUIRED }
                _uiState.update { it.copy(preparing = false, errorMessage = message) }
            }
        }
    }

    fun dismissConfirmation() {
        _uiState.update { it.copy(confirmationVisible = false) }
    }

    fun start(username: String, policy: LastFmImportNetworkPolicy) = launchAction {
        repository.startFullImport(username, policy)
        _uiState.update { it.copy(confirmationVisible = false) }
    }

    fun pause(username: String) = launchAction { repository.pauseImport(username) }
    fun resume(username: String) = launchAction { repository.resumeImport(username) }
    fun cancel(username: String) = launchAction { repository.cancelImport(username) }
    fun restart(username: String, policy: LastFmImportNetworkPolicy) = launchAction {
        repository.restartImport(username, policy)
    }
    fun repair(username: String) = launchAction { repository.repairMissingData(username) }
    fun delete(username: String) = launchAction { repository.deleteHistory(username) }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun launchAction(action: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { action() }.onFailure {
                showError("Last.fm history action failed. Saved progress was preserved; retry when ready.")
            }
        }
    }

    private fun showError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    private fun currentConnection(): ConnectionSummary {
        val active = connectivityManager.activeNetwork ?: return ConnectionSummary("Offline", false)
        val capabilities = connectivityManager.getNetworkCapabilities(active)
        val transport = when {
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Mobile data"
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true -> "VPN"
            else -> "Network"
        }
        val metered = connectivityManager.isActiveNetworkMetered
        return ConnectionSummary(if (metered) "$transport (metered)" else transport, metered)
    }

    private data class ConnectionSummary(val label: String, val metered: Boolean)
}

data class LastFmHistorySettingsUiState(
    val importState: LastFmHistoryImportState = LastFmHistoryImportState.NotDownloaded,
    val estimate: LastFmImportEstimate? = null,
    val connectionLabel: String = "Unknown",
    val metered: Boolean = false,
    val preparing: Boolean = false,
    val confirmationVisible: Boolean = false,
    val errorMessage: String? = null,
)
