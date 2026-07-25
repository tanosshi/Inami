package com.tanos.inami.feature.profile.viewmodel

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.SongPlayCount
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
    playStatsRepository: PlayStatsRepository,
    musicRepository: MusicRepository,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val refreshError = MutableStateFlow<String?>(null)

    private val libraryCounts = combine(
        musicRepository.observeSongs(),
        musicRepository.observeAlbums(),
    ) { songs, albums -> songs.size to albums.size }

    private val playStats = combine(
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

    private val localStats = combine(playStats, libraryCounts) { stats, (trackCount, albumCount) ->
        stats.copy(trackCount = trackCount, albumCount = albumCount)
    }

    val uiState: StateFlow<ProfileScreenUiState> =
        combine(
            lastFmRepository.observeProfile(),
            settingsRepository.observeSettings().map { it.scrobblingEnabled },
            refreshing,
            refreshError,
            localStats,
        ) { profile, lastFmEnabled, isRefreshing, error, stats ->
            ProfileScreenUiState(
                profile = profile,
                lastFmEnabled = lastFmEnabled,
                topTracks = stats.topTracks,
                topArtists = stats.topArtists,
                totalListeningMs = stats.totalListeningMs,
                localPlayCount = stats.totalPlayCount,
                localArtistCount = stats.artistCount,
                localAlbumCount = stats.albumCount,
                localTrackCount = stats.trackCount,
                isRefreshing = isRefreshing,
                refreshError = error,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ProfileScreenUiState(),
        )

    fun refresh() {
        val current = uiState.value
        if (refreshing.value || !current.profile.isLoggedIn) return
        viewModelScope.launch {
            refreshing.value = true
            refreshError.value = null
            when (val result = lastFmRepository.refreshProfile()) {
                is InamiResult.Error ->
                    refreshError.value = result.throwable.message
                        ?: result.throwable.userMessage
                        ?: "Could not refresh Last.fm"
                InamiResult.Loading, is InamiResult.Success -> Unit
            }
            refreshing.value = false
        }
    }

    private companion object {
        const val PROFILE_LIST_LIMIT = 12
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

private data class LocalProfileStats(
    val topTracks: List<SongPlayCount>,
    val topArtists: List<ArtistPlayCount>,
    val totalListeningMs: Long,
    val totalPlayCount: Long,
    val artistCount: Int,
    val albumCount: Int = 0,
    val trackCount: Int = 0,
)

data class ProfileScreenUiState(
    val profile: ProfileUiState = ProfileUiState(),
    val lastFmEnabled: Boolean = false,
    val topTracks: List<SongPlayCount> = emptyList(),
    val topArtists: List<ArtistPlayCount> = emptyList(),
    val totalListeningMs: Long = 0L,
    val localPlayCount: Long = 0L,
    val localArtistCount: Int = 0,
    val localAlbumCount: Int = 0,
    val localTrackCount: Int = 0,
    val isRefreshing: Boolean = false,
    val refreshError: String? = null,
)
