package com.tanos.inami.feature.shell.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.model.ProfileUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val lastFmRepository: Lazy<LastFmRepository>,
) : ViewModel() {

    val profileUiState: StateFlow<ProfileUiState> =
        flow { emitAll(lastFmRepository.get().observeProfile()) }
            .flowOn(Dispatchers.IO)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = ProfileUiState(),
            )

    fun requestSignIn(onAuthUrl: (String) -> Unit) {
        viewModelScope.launch {
            val result = lastFmRepository.get().requestAuthToken()
            if (result is InamiResult.Success) {
                onAuthUrl(result.data.authorizeUrl)
            }
        }
    }

    fun signOut() {
        viewModelScope.launch { lastFmRepository.get().signOut() }
    }
}
