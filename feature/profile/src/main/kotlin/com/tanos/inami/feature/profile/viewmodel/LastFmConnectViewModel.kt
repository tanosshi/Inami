package com.tanos.inami.feature.profile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AuthRequest
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.model.ProfileUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LastFmConnectViewModel @Inject constructor(
    private val lastFmRepository: LastFmRepository,
) : ViewModel() {

    private val _authState = MutableStateFlow<LastFmAuthState>(LastFmAuthState.Idle)
    val authState: StateFlow<LastFmAuthState> = _authState.asStateFlow()

    val profile: StateFlow<ProfileUiState> =
        lastFmRepository.observeProfile().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ProfileUiState(),
        )

    fun requestAuth() {
        if (_authState.value is LastFmAuthState.AwaitingApproval) return
        _authState.value = LastFmAuthState.Requesting
        viewModelScope.launch {
            when (val result = lastFmRepository.requestAuthToken()) {
                is InamiResult.Success ->
                    _authState.value = LastFmAuthState.AwaitingApproval(result.data)
                is InamiResult.Error ->
                    _authState.value = LastFmAuthState.Error(result.throwable.message ?: "Could not start Last.fm sign-in")
                InamiResult.Loading -> _authState.value = LastFmAuthState.Requesting
            }
        }
    }

    fun completeAuth() {
        val pending = (_authState.value as? LastFmAuthState.AwaitingApproval)?.request ?: return
        _authState.value = LastFmAuthState.Completing
        viewModelScope.launch {
            when (val result = lastFmRepository.completeAuth(pending.token)) {
                is InamiResult.Success -> _authState.value = LastFmAuthState.Connected
                is InamiResult.Error ->
                    _authState.value = LastFmAuthState.Error(result.throwable.message ?: "Last.fm sign-in failed")
                InamiResult.Loading -> _authState.value = LastFmAuthState.Completing
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            lastFmRepository.signOut()
            _authState.value = LastFmAuthState.Idle
        }
    }

    fun dismissError() {
        _authState.value = LastFmAuthState.Idle
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

sealed interface LastFmAuthState {
    data object Idle : LastFmAuthState
    data object Requesting : LastFmAuthState

    data class AwaitingApproval(val request: AuthRequest) : LastFmAuthState
    data object Completing : LastFmAuthState
    data object Connected : LastFmAuthState
    data class Error(val message: String) : LastFmAuthState
}
