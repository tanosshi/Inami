package com.tanos.inami.feature.profile.viewmodel

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AuthRequest
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.network.lastfm.LastFmDebugLog
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LastFmConnectViewModel @Inject constructor(
    private val lastFmRepository: LastFmRepository,
) : ViewModel() {
    private val _authState = MutableStateFlow<LastFmAuthState>(LastFmAuthState.Idle)
    private var authJob: Job? = null
    val authState: StateFlow<LastFmAuthState> = _authState.asStateFlow()

    val profile: StateFlow<ProfileUiState> =
        lastFmRepository.observeProfile().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ProfileUiState(),
        )

    init {
        LastFmDebugLog.i("ui/viewModel", "LastFmConnectViewModel created")
    }

    fun requestAuth() {
        if (_authState.value.isBusyOrAwaiting()) {
            LastFmDebugLog.w("ui/requestAuth", "Ignored because state=${_authState.value.logName()}")
            return
        }
        setState(LastFmAuthState.Requesting, "Connect button pressed")
        authJob = viewModelScope.launch {
            runCatching { lastFmRepository.requestAuthToken() }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    LastFmDebugLog.e("ui/requestAuth", "Repository call threw outside InamiResult", error)
                    setState(LastFmAuthState.Error(LastFmDebugLog.describe(error)), "Unexpected failure")
                }
                .onSuccess { result ->
                    when (result) {
                        is InamiResult.Success -> {
                            LastFmDebugLog.i(
                                "ui/requestAuth",
                                "Token request succeeded: token=${LastFmDebugLog.redacted(result.data.token)}",
                            )
                            setState(LastFmAuthState.AwaitingApproval(result.data), "Browser approval required")
                        }
                        is InamiResult.Error -> {
                            LastFmDebugLog.e("ui/requestAuth", "Token request failed", result.throwable)
                            setState(
                                LastFmAuthState.Error(
                                    result.throwable.userMessage ?: "Could not start Last.fm sign-in",
                                ),
                                "Token request error",
                            )
                        }
                        InamiResult.Loading -> setState(LastFmAuthState.Requesting, "Repository loading")
                    }
                }
        }
    }

    fun completeAuth() {
        val pending = (_authState.value as? LastFmAuthState.AwaitingApproval)?.request
        if (pending == null) {
            LastFmDebugLog.w("ui/completeAuth", "Ignored because there is no pending token")
            return
        }
        setState(LastFmAuthState.Completing, "User says browser approval is complete")
        authJob = viewModelScope.launch {
            runCatching { lastFmRepository.completeAuth(pending.token) }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    LastFmDebugLog.e("ui/completeAuth", "Repository call threw outside InamiResult", error)
                    setState(LastFmAuthState.Error(LastFmDebugLog.describe(error)), "Unexpected failure")
                }
                .onSuccess { result ->
                    when (result) {
                        is InamiResult.Success -> {
                            LastFmDebugLog.i(
                                "ui/completeAuth",
                                "Session exchange succeeded for ${result.data.profile.username}",
                            )
                            setState(LastFmAuthState.Verification(result.data), "Show account verification")
                        }
                        is InamiResult.Error -> {
                            LastFmDebugLog.e("ui/completeAuth", "Session exchange failed", result.throwable)
                            setState(
                                LastFmAuthState.Error(
                                    result.throwable.userMessage ?: "Last.fm sign-in failed",
                                ),
                                "Session exchange error",
                            )
                        }
                        InamiResult.Loading -> setState(LastFmAuthState.Completing, "Repository loading")
                    }
                }
        }
    }

    fun confirmConnection() {
        val verification = (_authState.value as? LastFmAuthState.Verification)
        if (verification == null) {
            LastFmDebugLog.w("ui/confirm", "Ignored because no account is being verified")
            return
        }
        if (verification.isConfirming) {
            LastFmDebugLog.w("ui/confirm", "Ignored duplicate confirmation click")
            return
        }
        setState(verification.copy(isConfirming = true, errorMessage = null), "Confirmation started")
        authJob = viewModelScope.launch {
            when (val result = lastFmRepository.confirmAuth()) {
                is InamiResult.Success -> {
                    LastFmDebugLog.i("ui/confirm", "Connection saved")
                    setState(LastFmAuthState.Connected, "Connection complete")
                }
                is InamiResult.Error -> {
                    LastFmDebugLog.e("ui/confirm", "Connection save failed", result.throwable)
                    setState(
                        verification.copy(
                            errorMessage = result.throwable.userMessage ?: "Could not save Last.fm connection",
                        ),
                        "Connection save error",
                    )
                }
                InamiResult.Loading -> LastFmDebugLog.d("ui/confirm", "Repository reports loading")
            }
        }
    }

    fun consumeConnected() {
        if (_authState.value is LastFmAuthState.Connected) {
            setState(LastFmAuthState.Idle, "Connected event consumed")
        }
    }

    fun cancelConnection() {
        LastFmDebugLog.i("ui/cancel", "Cancelling current auth flow from state=${_authState.value.logName()}")
        val pendingJob = authJob
        authJob = null
        pendingJob?.cancel()
        viewModelScope.launch {
            pendingJob?.join()
            lastFmRepository.cancelAuth()
            setState(LastFmAuthState.Idle, "Auth cancelled")
        }
    }

    fun signOut() {
        LastFmDebugLog.i("ui/signOut", "Logout requested")
        viewModelScope.launch {
            lastFmRepository.signOut()
            setState(LastFmAuthState.Idle, "Signed out")
        }
    }

    fun dismissError() {
        setState(LastFmAuthState.Idle, "Error dismissed")
    }

    private fun setState(newState: LastFmAuthState, reason: String) {
        val old = _authState.value
        _authState.value = newState
        LastFmDebugLog.d(
            stage = "ui/state",
            message = "${old.logName()} -> ${newState.logName()} | $reason",
        )
    }

    private fun LastFmAuthState.logName(): String = when (this) {
        LastFmAuthState.Idle -> "Idle"
        LastFmAuthState.Requesting -> "Requesting"
        is LastFmAuthState.AwaitingApproval -> "AwaitingApproval(token=${LastFmDebugLog.redacted(request.token)})"
        LastFmAuthState.Completing -> "Completing"
        is LastFmAuthState.Verification -> "Verification(user=${data.profile.username}, confirming=$isConfirming)"
        LastFmAuthState.Connected -> "Connected"
        is LastFmAuthState.Error -> "Error(${message.take(200)})"
    }

    private fun LastFmAuthState.isBusyOrAwaiting(): Boolean =
        this is LastFmAuthState.Requesting ||
            this is LastFmAuthState.Completing ||
            this is LastFmAuthState.AwaitingApproval ||
            this is LastFmAuthState.Verification

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

sealed interface LastFmAuthState {
    data object Idle : LastFmAuthState
    data object Requesting : LastFmAuthState
    data class AwaitingApproval(val request: AuthRequest) : LastFmAuthState
    data object Completing : LastFmAuthState
    data class Verification(
        val data: LastFmVerification,
        val isConfirming: Boolean = false,
        val errorMessage: String? = null,
    ) : LastFmAuthState
    data object Connected : LastFmAuthState
    data class Error(val message: String) : LastFmAuthState
}
