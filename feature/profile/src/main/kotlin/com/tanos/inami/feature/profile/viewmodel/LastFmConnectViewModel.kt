package com.tanos.inami.feature.profile.viewmodel

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AuthRequest
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.network.lastfm.LASTFM_PRO_REQUIRED
import com.tanos.inami.network.lastfm.LastFmApiException
import com.tanos.inami.network.lastfm.LastFmDebugLog
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LastFmConnectViewModel @Inject constructor(
    private val lastFmRepository: LastFmRepository,
    accessRepository: LastFmAccessRepository,
) : ViewModel() {
    private val _authState = MutableStateFlow<LastFmAuthState>(LastFmAuthState.Idle)
    private val _isRefreshing = MutableStateFlow(false)
    private val messages = Channel<String>(Channel.BUFFERED)
    private var authJob: Job? = null
    val authState: StateFlow<LastFmAuthState> = _authState.asStateFlow()
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    val messageFlow: Flow<String> = messages.receiveAsFlow()

    val profile: StateFlow<ProfileUiState> =
        lastFmRepository.observeProfile().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ProfileUiState(),
        )

    /** The API key may only sign in and scrobble, so the screen promises nothing else. */
    val scrobblesOnly: StateFlow<Boolean> = accessRepository.changes.map { it.scrobblesOnly }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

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
                                    result.throwable.keyProblemMessage()
                                        ?: result.throwable.userMessage
                                        ?: "Could not start Last.fm sign-in",
                                ),
                                "Token request error",
                            )
                        }
                        InamiResult.Loading -> setState(LastFmAuthState.Requesting, "Repository loading")
                    }
                }
        }
    }

    /**
     * Exchanges the approved token for a session. [automatic] checks run when the user returns from the browser,
     * so an unapproved token quietly keeps waiting instead of surfacing an error.
     */
    fun completeAuth(automatic: Boolean = false) {
        val awaiting = _authState.value as? LastFmAuthState.AwaitingApproval
        if (awaiting == null || awaiting.isChecking) {
            LastFmDebugLog.w("ui/completeAuth", "Ignored because state=${_authState.value.logName()}")
            return
        }
        setState(awaiting.copy(isChecking = true, notApprovedYet = false), "Checking approval (automatic=$automatic)")
        authJob = viewModelScope.launch {
            val result = try {
                lastFmRepository.completeAuth(awaiting.request.token)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                InamiResult.Error(error)
            }
            when (result) {
                is InamiResult.Success -> {
                    LastFmDebugLog.i("ui/completeAuth", "Session exchange succeeded for ${result.data.profile.username}")
                    setState(LastFmAuthState.Verification(result.data), "Show account verification")
                    if (result.data.profile.avatarUrl.isNullOrBlank()) loadPendingPicture(result.data.profile.username)
                }
                is InamiResult.Error -> {
                    val code = (result.throwable as? LastFmApiException)?.code
                    LastFmDebugLog.w("ui/completeAuth", "Session exchange failed (code=$code)", result.throwable)
                    when {
                        code == TOKEN_NOT_AUTHORIZED -> setState(
                            awaiting.copy(isChecking = false, notApprovedYet = !automatic),
                            "Token not approved yet",
                        )
                        automatic && code == null -> setState(awaiting.copy(isChecking = false), "Automatic check failed")
                        code == TOKEN_EXPIRED || code == TOKEN_INVALID -> setState(
                            LastFmAuthState.Error("That sign-in link expired. Start again to get a fresh one."),
                            "Token expired",
                        )
                        else -> setState(
                            LastFmAuthState.Error(result.throwable.userMessage ?: "Last.fm sign-in failed"),
                            "Session exchange error",
                        )
                    }
                }
                InamiResult.Loading -> Unit
            }
        }
    }

    private fun loadPendingPicture(username: String) {
        viewModelScope.launch {
            val picture = lastFmRepository.pendingAccountPicture() ?: return@launch
            val shown = _authState.value as? LastFmAuthState.Verification ?: return@launch
            if (shown.data.profile.username != username) return@launch
            val profile = shown.data.profile.copy(avatarUrl = picture)
            setState(shown.copy(data = shown.data.copy(profile = profile)), "Account picture loaded")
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

    /** "Not me": drops the shown account and returns to the start so another one can be approved. */
    fun startOver() {
        cancelPending { setState(LastFmAuthState.Idle, "Started over") }
    }

    fun cancelConnection() {
        LastFmDebugLog.i("ui/cancel", "Cancelling current auth flow from state=${_authState.value.logName()}")
        cancelPending { setState(LastFmAuthState.Idle, "Auth cancelled") }
    }

    fun refreshProfile() {
        if (_isRefreshing.value) return
        _isRefreshing.value = true
        viewModelScope.launch {
            try {
                val refreshed = lastFmRepository.refreshProfile()
                if (refreshed is InamiResult.Error) {
                    val proRequired = (refreshed.throwable as? LastFmApiException)?.code == LASTFM_PRO_REQUIRED
                    messages.send(
                        if (proRequired) {
                            "Last.fm shares profiles only with API keys that have Last.fm Pro."
                        } else {
                            "Couldn't reach Last.fm. Showing your saved profile."
                        },
                    )
                }
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun signOut() {
        LastFmDebugLog.i("ui/signOut", "Logout requested")
        viewModelScope.launch {
            lastFmRepository.signOut()
            setState(LastFmAuthState.Idle, "Signed out")
            messages.send("Logged out of Last.fm")
        }
    }

    private fun cancelPending(then: () -> Unit) {
        val pendingJob = authJob
        authJob = null
        pendingJob?.cancel()
        viewModelScope.launch {
            pendingJob?.join()
            lastFmRepository.cancelAuth()
            then()
        }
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
        is LastFmAuthState.AwaitingApproval ->
            "AwaitingApproval(token=${LastFmDebugLog.redacted(request.token)}, checking=$isChecking)"
        is LastFmAuthState.Verification -> "Verification(user=${data.profile.username}, confirming=$isConfirming)"
        LastFmAuthState.Connected -> "Connected"
        is LastFmAuthState.Error -> "Error(${message.take(200)})"
    }

    private fun LastFmAuthState.isBusyOrAwaiting(): Boolean =
        this is LastFmAuthState.Requesting ||
            this is LastFmAuthState.AwaitingApproval ||
            this is LastFmAuthState.Verification

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val TOKEN_INVALID = 4
        const val TOKEN_NOT_AUTHORIZED = 14
        const val TOKEN_EXPIRED = 15
    }
}

sealed interface LastFmAuthState {
    data object Idle : LastFmAuthState
    data object Requesting : LastFmAuthState
    data class AwaitingApproval(
        val request: AuthRequest,
        val isChecking: Boolean = false,
        val notApprovedYet: Boolean = false,
    ) : LastFmAuthState
    data class Verification(
        val data: LastFmVerification,
        val isConfirming: Boolean = false,
        val errorMessage: String? = null,
    ) : LastFmAuthState
    data object Connected : LastFmAuthState
    data class Error(val message: String) : LastFmAuthState
}

private fun Throwable.keyProblemMessage(): String? = when ((this as? LastFmApiException)?.code) {
    10 -> "Last.fm rejected Inami's API key. Add your own key in Settings › Accounts & sources › Last.fm, then sign in."
    26 -> "Last.fm suspended Inami's API key. Add your own key in Settings › Accounts & sources › Last.fm, then sign in."
    13 -> "The API key's shared secret doesn't match. Check it in Settings › Accounts & sources › Last.fm."
    else -> null
}
