package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.AutoPlaylistRepository
import com.tanos.inami.data.AutoPlaylistStatus
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AutoPlaylistKind
import com.tanos.inami.model.ListeningHabitsSettings
import com.tanos.inami.model.OnlineMixSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ListeningHabitsUiState(
    val loaded: Boolean = false,
    val habits: ListeningHabitsSettings = ListeningHabitsSettings(),
    val smartShuffleEnabled: Boolean = false,
    val offlineMode: Boolean = false,
    val autoPlaylists: Map<AutoPlaylistKind, AutoPlaylistStatus> = emptyMap(),
) {
    val anyAutoPlaylistRefreshing: Boolean get() = autoPlaylists.values.any(AutoPlaylistStatus::refreshing)
}

@HiltViewModel
class ListeningHabitsSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val autoPlaylistRepository: AutoPlaylistRepository,
) : ViewModel() {

    val uiState: StateFlow<ListeningHabitsUiState> =
        combine(
            settingsRepository.observeSettings(),
            autoPlaylistRepository.observeStatus().onStart { emit(emptyMap()) },
        ) { settings, statuses ->
            ListeningHabitsUiState(
                loaded = true,
                habits = settings.listeningHabits,
                smartShuffleEnabled = settings.smartShuffleEnabled,
                offlineMode = settings.networking.offlineMode,
                autoPlaylists = statuses,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListeningHabitsUiState())

    fun setSkipAwareRanking(enabled: Boolean) = updateHabits { it.copy(skipAwareRanking = enabled) }

    fun setAutoPlaylistEnabled(kind: AutoPlaylistKind, enabled: Boolean) {
        viewModelScope.launch { autoPlaylistRepository.setEnabled(kind, enabled) }
    }

    fun refreshAutoPlaylists() = autoPlaylistRepository.refreshInBackground()

    fun setOnlineMixEnabled(enabled: Boolean) = updateOnlineMix { it.copy(enabled = enabled) }

    fun setOnlineMixUnderplayed(enabled: Boolean) = updateOnlineMix { it.copy(includeUnderplayed = enabled) }

    fun setOnlineMixForgotten(enabled: Boolean) = updateOnlineMix { it.copy(includeForgotten = enabled) }

    fun setOnlineMixInterval(songs: Int) = updateOnlineMix { it.copy(interval = songs) }

    private fun updateOnlineMix(transform: (OnlineMixSettings) -> OnlineMixSettings) =
        updateHabits { it.copy(onlineMix = transform(it.onlineMix)) }

    private fun updateHabits(transform: (ListeningHabitsSettings) -> ListeningHabitsSettings) {
        viewModelScope.launch { settingsRepository.updateListeningHabits(transform) }
    }
}
