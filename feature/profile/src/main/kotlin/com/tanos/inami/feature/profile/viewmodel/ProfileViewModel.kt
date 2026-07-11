package com.tanos.inami.feature.profile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.ProfileUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val lastFmRepository: LastFmRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val refreshError = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ProfileScreenUiState> =
        combine(
            lastFmRepository.observeProfile(),
            settingsRepository.observeSettings().map { it.scrobblingEnabled },
            refreshing,
            refreshError,
        ) { profile, lastFmEnabled, isRefreshing, error ->
            ProfileScreenUiState(
                profile = profile,
                lastFmEnabled = lastFmEnabled,
                isRefreshing = isRefreshing,
                refreshError = error,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ProfileScreenUiState(),
        )

    fun refresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            refreshError.value = null
            when (val result = lastFmRepository.refreshProfile()) {
                is InamiResult.Error ->
                    refreshError.value = result.throwable.message ?: "Could not refresh Last.fm"
                InamiResult.Loading, is InamiResult.Success -> Unit
            }
            refreshing.value = false
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

data class ProfileScreenUiState(
    val profile: ProfileUiState = ProfileUiState(),
    val lastFmEnabled: Boolean = false,
    val isRefreshing: Boolean = false,
    val refreshError: String? = null,
)
