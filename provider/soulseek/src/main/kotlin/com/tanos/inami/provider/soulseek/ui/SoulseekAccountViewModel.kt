package com.tanos.inami.provider.soulseek.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.feature.shell.settings.SoulseekSettingsUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class SoulseekUsage(
    val search: Boolean = false,
    val streaming: Boolean = false,
    val catalogAvailable: Boolean = false,
) {
    val any: Boolean get() = search || streaming
}

/** Soulseek on/off, sign-in and sign-out, shared by Settings, the setup guide and the search sign-in card. */
@HiltViewModel
internal class SoulseekAccountViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val repository: SoulseekRepository,
    private val controller: SoulseekDownloadController,
) : ViewModel() {
    private val progress = MutableStateFlow(SoulseekSettingsUiState())

    val enabled: StateFlow<Boolean> = settingsRepository.observeSettings()
        .map { it.soulseekSearchEnabled }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** Null until the settings are read, so the page never shows Soulseek as off for a moment. */
    val usage: StateFlow<SoulseekUsage?> = settingsRepository.observeSettings()
        .map { SoulseekUsage(it.soulseekSearchEnabled, it.soulseekStreamingEnabled, it.soulseekStreamingCatalogAvailable) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val savedUsername: StateFlow<String> = settingsRepository.observeSettings()
        .map { it.soulseekUsername }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "")

    val account: StateFlow<SoulseekSettingsUiState> = combine(repository.account, progress) { name, state ->
        state.copy(connectedUsername = name?.takeIf(String::isNotBlank))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SoulseekSettingsUiState())

    /** Null until the account is known, so a signed-in user never sees the sign-in card flash. */
    val signedIn: StateFlow<Boolean?> = repository.account
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** On brings back the search results; playing through Soulseek is a choice of its own. */
    fun setEnabled(enabled: Boolean) = if (enabled) setSearchEnabled(true) else turnOff()

    fun setSearchEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSoulseekSearchEnabled(enabled) }
    }

    fun setStreamingEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSoulseekStreamingEnabled(enabled) }
    }

    fun turnOff() {
        viewModelScope.launch {
            settingsRepository.setSoulseekStreamingEnabled(false)
            settingsRepository.setSoulseekSearchEnabled(false)
        }
    }

    fun signIn(username: String, password: String, enableOnSuccess: Boolean = false, onSignedIn: () -> Unit = {}) {
        if (progress.value.isLoggingIn) return
        if (username.isBlank() || password.isEmpty()) {
            progress.value = SoulseekSettingsUiState(status = "Enter your Soulseek username and password.")
            return
        }
        progress.value = SoulseekSettingsUiState(isLoggingIn = true)
        viewModelScope.launch {
            try {
                controller.signIn(username, password)
                if (enableOnSuccess) settingsRepository.setSoulseekSearchEnabled(true)
                progress.value = SoulseekSettingsUiState()
                onSignedIn()
            } catch (cancelled: CancellationException) {
                progress.value = SoulseekSettingsUiState()
                throw cancelled
            } catch (error: Exception) {
                progress.value = SoulseekSettingsUiState(status = error.toUserMessage("Couldn't sign in to Soulseek. Try again."))
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            try {
                repository.logout()
                settingsRepository.setSoulseekUsername("")
                progress.value = SoulseekSettingsUiState()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                progress.value = SoulseekSettingsUiState(status = error.toUserMessage("Sign out failed. Try again."))
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
