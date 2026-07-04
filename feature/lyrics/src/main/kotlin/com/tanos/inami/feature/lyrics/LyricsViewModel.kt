package com.tanos.inami.feature.lyrics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.PlaybackState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val lyricsRepository: LyricsRepository,
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val sourceReport: StateFlow<com.tanos.inami.model.LyricsSourceReport?> =
        combine(lyricsRepository.lastSourceReport, playerController.state) { report, playback ->
            // Drop reports produced for a previous song so the dialog never shows stale attempts.
            report?.takeIf { it.songId == null || it.songId == playback.currentSong?.id }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val transient = MutableStateFlow(TransientState())
    private val syncUpgradeAttempts = mutableSetOf<Long>()

    val positionMs: StateFlow<Long> =
        playerController.state
            .map { it.positionMs }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val uiState: StateFlow<LyricsUiState> =
        combine(
            playerController.state.distinctUntilChanged { a, b -> a.currentSong?.id == b.currentSong?.id },
            transient,
        ) { playback, transientState -> playback to transientState }
            .flatMapLatest { (playback, transientState) ->
                val song = playback.currentSong
                if (song == null) {
                    flowOf(LyricsUiState())
                } else {
                    lyricsRepository.observeLyrics(song.id).map { lyrics ->
                        LyricsUiState(
                            lyrics = lyrics,
                            songId = song.id,
                            title = song.title,
                            artist = song.artist,
                            artworkUri = song.artworkUri,
                            isPlaying = playback.isPlaying,
                            isLoading = transientState.loadingSongId == song.id,
                            errorMessage = transientState.errorForSongId
                                ?.takeIf { transientState.errorSongId == song.id },
                        )
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsUiState())

    init {
        viewModelScope.launch {
            uiState.collectLatest { state ->
                val songId = state.songId
                val needsSyncedUpgrade = state.lyrics is Lyrics.None || state.lyrics is Lyrics.Plain
                if (
                    songId != null &&
                    needsSyncedUpgrade &&
                    !state.isLoading &&
                    syncUpgradeAttempts.add(songId)
                ) {
                    onLoad()
                }
            }
        }

        viewModelScope.launch {
            settingsRepository.observeSettings()
                .map { Triple(it.themeMode, it.themePresetId, it.uiPreset) }
                .distinctUntilChanged()
                .drop(1)
                .collectLatest {
                    playerController.state.value.currentSong?.id?.let(syncUpgradeAttempts::remove)
                    onLoad()
                }
        }
    }

    fun onLoad() {
        val playback: PlaybackState = playerController.state.value
        val song = playback.currentSong ?: return
        transient.update { it.copy(loadingSongId = song.id, errorForSongId = null, errorSongId = null) }
        viewModelScope.launch {
            val result = lyricsRepository.load(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                album = song.album,
            )
            transient.update { current ->
                when (result) {
                    is InamiResult.Success ->
                        current.copy(loadingSongId = null, errorForSongId = null, errorSongId = null)

                    is InamiResult.Error ->
                        current.copy(
                            loadingSongId = null,
                            errorForSongId = result.throwable.message ?: "Couldn't load lyrics",
                            errorSongId = song.id,
                        )

                    InamiResult.Loading ->
                        current.copy(loadingSongId = song.id)
                }
            }
        }
    }

    fun onSeek(positionMs: Long) {
        playerController.seekTo(positionMs)
    }

    fun onTogglePlayPause() {
        if (playerController.state.value.isPlaying) {
            playerController.pause()
        } else {
            playerController.play()
        }
    }

    private data class TransientState(
        val loadingSongId: Long? = null,
        val errorForSongId: String? = null,
        val errorSongId: Long? = null,
    )
}
