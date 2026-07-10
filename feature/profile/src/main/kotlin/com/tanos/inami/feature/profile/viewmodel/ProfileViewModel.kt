package com.tanos.inami.feature.profile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.EnergyScore
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.SongPlayCount
import com.tanos.inami.model.TagWeight
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModel @Inject constructor(
    private val lastFmRepository: LastFmRepository,
    recommendationRepository: RecommendationRepository,
    playStatsRepository: PlayStatsRepository,
) : ViewModel() {
    private val refreshGeneration = MutableStateFlow(0)
    private val refreshing = MutableStateFlow(false)

    private val profile =
        refreshGeneration.flatMapLatest { generation ->
            lastFmRepository.observeProfile()
                .onEach {
                    if (generation > 0) refreshing.value = false
                }
                .catch {
                    refreshing.value = false
                    emit(ProfileUiState())
                }
        }

    private val localStats =
        combine(
            playStatsRepository.observeTopSongs(limit = PROFILE_LIST_LIMIT),
            playStatsRepository.observeTopArtists(limit = PROFILE_LIST_LIMIT),
            playStatsRepository.observeTotalListeningMs(),
            playStatsRepository.observeTotalPlayCount(),
            playStatsRepository.observePlayedArtistCount(),
        ) { tracks, artists, listeningMs, playCount, artistCount ->
            LocalProfileStats(
                topTracks = tracks,
                topArtists = artists,
                totalListeningMs = listeningMs,
                totalPlayCount = playCount,
                artistCount = artistCount,
            )
        }

    val uiState: StateFlow<ProfileScreenUiState> =
        combine(
            profile,
            recommendationRepository.observeTagCloud(),
            recommendationRepository.observeEnergyScore(),
            localStats,
            refreshing,
        ) { profile, tags, energy, stats, isRefreshing ->
            ProfileScreenUiState(
                profile = profile,
                tagCloud = tags,
                energyScore = energy,
                topTracks = stats.topTracks,
                topArtists = stats.topArtists,
                totalListeningMs = stats.totalListeningMs,
                localPlayCount = stats.totalPlayCount,
                localArtistCount = stats.artistCount,
                isRefreshing = isRefreshing,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ProfileScreenUiState(),
        )

    fun refresh() {
        if (refreshing.value) return
        refreshing.value = true
        refreshGeneration.update { it + 1 }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val PROFILE_LIST_LIMIT = 5
    }
}

private data class LocalProfileStats(
    val topTracks: List<SongPlayCount>,
    val topArtists: List<ArtistPlayCount>,
    val totalListeningMs: Long,
    val totalPlayCount: Long,
    val artistCount: Int,
)

data class ProfileScreenUiState(
    val profile: ProfileUiState = ProfileUiState(),
    val tagCloud: List<TagWeight> = emptyList(),
    val energyScore: EnergyScore = EnergyScore(localDate = "", energy = 0, mainstream = 0),
    val topTracks: List<SongPlayCount> = emptyList(),
    val topArtists: List<ArtistPlayCount> = emptyList(),
    val totalListeningMs: Long = 0,
    val localPlayCount: Long = 0,
    val localArtistCount: Int = 0,
    val isRefreshing: Boolean = false,
)
