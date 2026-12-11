package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.DistributionFeatures
import com.tanos.inami.data.AutoPlaylistRepository
import com.tanos.inami.data.SoundPlaylistRepository
import com.tanos.inami.data.SoundPlaylistsStatus
import com.tanos.inami.data.AutoPlaylistStatus
import com.tanos.inami.data.HabitDataReadiness
import com.tanos.inami.data.ListeningHabitsRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AutoPlaylistKind
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.ListeningHabitsSettings
import com.tanos.inami.model.OnlineMixSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.tanos.inami.data.MusicRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private const val EXCLUSION_REFRESH_DELAY_MS = 800L

data class ListeningHabitsUiState(
    val loaded: Boolean = false,
    val habits: ListeningHabitsSettings = ListeningHabitsSettings(),
    val smartShuffleEnabled: Boolean = false,
    val offlineMode: Boolean = false,
    val onlineMixAvailable: Boolean = false,
    val autoPlaylists: Map<AutoPlaylistKind, AutoPlaylistStatus> = emptyMap(),
) {
    val anyAutoPlaylistRefreshing: Boolean get() = autoPlaylists.values.any(AutoPlaylistStatus::refreshing)
}

@HiltViewModel
class ListeningHabitsSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val autoPlaylistRepository: AutoPlaylistRepository,
    private val soundPlaylistRepository: SoundPlaylistRepository,
    habitsRepository: ListeningHabitsRepository,
    musicRepository: MusicRepository,
    distributionFeatures: DistributionFeatures,
) : ViewModel(), ExclusionSource {

    private val onlineMixAvailable = distributionFeatures.onlineMusic

    private var exclusionRefresh: Job? = null

    override val artistSuggestions: StateFlow<List<String>> = musicRepository.observeArtists()
        .map { artists -> artists.sortedByDescending { it.trackCount }.map { it.name }.filter(String::isNotBlank).distinct() }
        .flowOn(Dispatchers.Default)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    override val genreSuggestions: StateFlow<List<String>> = musicRepository.observeGenres()
        .map { genres -> genres.sortedByDescending { it.trackCount }.map { it.name }.filter(String::isNotBlank).distinct() }
        .flowOn(Dispatchers.Default)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val readiness: StateFlow<HabitDataReadiness?> =
        habitsRepository.observeReadiness()
            .catch { }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val uiState: StateFlow<ListeningHabitsUiState> =
        combine(
            settingsRepository.observeSettings(),
            autoPlaylistRepository.observeStatus().onStart { emit(emptyMap()) },
        ) { settings, statuses ->
            ListeningHabitsUiState(
                loaded = true,
                habits = settings.listeningHabits,
                smartShuffleEnabled = settings.smartShuffleEnabled,
                offlineMode = settings.networking.isOffline,
                onlineMixAvailable = onlineMixAvailable,
                autoPlaylists = statuses,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListeningHabitsUiState())

    val soundPlaylists: StateFlow<SoundPlaylistsStatus> = soundPlaylistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SoundPlaylistsStatus())

    fun setSoundPlaylistsEnabled(enabled: Boolean) {
        viewModelScope.launch { soundPlaylistRepository.setEnabled(enabled) }
    }

    fun setSoundPlaylistLimit(limit: Int) {
        viewModelScope.launch { soundPlaylistRepository.setLimit(limit) }
    }

    fun setSkipAwareRanking(enabled: Boolean) = updateHabits { it.copy(skipAwareRanking = enabled) }

    fun setAutoPlaylistEnabled(kind: AutoPlaylistKind, enabled: Boolean) {
        viewModelScope.launch { autoPlaylistRepository.setEnabled(kind, enabled) }
    }

    fun refreshAutoPlaylists() = autoPlaylistRepository.refreshInBackground()

    fun refreshAutoPlaylist(kind: AutoPlaylistKind) = autoPlaylistRepository.refreshInBackground(setOf(kind))

    fun enableLastFmTracking() {
        viewModelScope.launch {
            val networking = settingsRepository.observeSettings().first().networking
            settingsRepository.setNetworking(networking.copy(lastFmTrackingEnabled = true))
        }
    }

    fun showLastFmListeningHabits() {
        viewModelScope.launch {
            settingsRepository.updateLastFmPreferences {
                it.copy(hiddenSurfaces = it.hiddenSurfaces - LastFmSurface.LISTENING_HABITS)
            }
        }
    }

    fun setOnlineMixEnabled(enabled: Boolean) = updateOnlineMix { it.copy(enabled = enabled) }


    fun setOnlineRadioHoldToStart(enabled: Boolean) = updateOnlineMix { it.copy(holdToStart = enabled) }

    fun setOnlineMixUnderplayed(enabled: Boolean) = updateOnlineMix { it.copy(includeUnderplayed = enabled) }

    fun setOnlineMixForgotten(enabled: Boolean) = updateOnlineMix { it.copy(includeForgotten = enabled) }

    fun setOnlineMixInterval(songs: Int) = updateOnlineMix { it.copy(interval = songs) }

    fun setOnlineMixLookahead(picks: Int) = updateOnlineMix {
        it.copy(lookahead = picks.coerceIn(com.tanos.inami.model.ONLINE_MIX_LOOKAHEAD_RANGE))
    }

    override fun addExclusion(artist: Boolean, value: String) = updateExclusions(artist) { it + value.trim() }

    override fun removeExclusion(artist: Boolean, value: String) = updateExclusions(artist) { it - value }

    private fun updateExclusions(artist: Boolean, transform: (Set<String>) -> Set<String>) {
        viewModelScope.launch {
            settingsRepository.updateListeningHabits { habits ->
                if (artist) {
                    habits.copy(autoPlaylistExcludedArtists = transform(habits.autoPlaylistExcludedArtists).filterTo(LinkedHashSet(), String::isNotBlank))
                } else {
                    habits.copy(autoPlaylistExcludedGenres = transform(habits.autoPlaylistExcludedGenres).filterTo(LinkedHashSet(), String::isNotBlank))
                }
            }
            exclusionRefresh?.cancel()
            exclusionRefresh = launch {
                delay(EXCLUSION_REFRESH_DELAY_MS)
                autoPlaylistRepository.refreshInBackground(redraw = false)
            }
        }
    }

    private fun updateOnlineMix(transform: (OnlineMixSettings) -> OnlineMixSettings) =
        updateHabits { it.copy(onlineMix = transform(it.onlineMix)) }

    private fun updateHabits(transform: (ListeningHabitsSettings) -> ListeningHabitsSettings) {
        viewModelScope.launch { settingsRepository.updateListeningHabits(transform) }
    }
}
