package com.tanos.inami.feature.shell.settings.look

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.CornerSettings
import com.tanos.inami.model.Song
import com.tanos.inami.model.corners
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CornerEditorViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    musicRepository: MusicRepository,
    player: PlayerController,
) : ViewModel() {

    /** Null until the stored settings are read. */
    val corners: StateFlow<CornerSettings?> = settingsRepository.observeSettings()
        .map { it.corners }
        .distinctUntilChanged()
        .stateIn(viewModelScope, WhileShown, null)

    /** Songs with covers to try the corners on: what plays now, then what was added last. */
    val songs: StateFlow<List<Song>> = combine(
        player.state.map { it.currentSong }.distinctUntilChanged { old, new -> old?.id == new?.id },
        musicRepository.observeRecentlyAddedSongs(SONG_POOL),
    ) { playing, recent -> previewSongs(playing, recent) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, WhileShown, emptyList())

    private val history = MutableStateFlow(emptyList<CornerSettings>())
    val canUndo: StateFlow<Boolean> = history.map { it.isNotEmpty() }.stateIn(viewModelScope, WhileShown, false)

    fun update(transform: (CornerSettings) -> CornerSettings) {
        viewModelScope.launch {
            var before: CornerSettings? = null
            settingsRepository.updateCorners { now ->
                transform(now).also { next -> before = now.takeIf { it != next } }
            }
            before?.let { old -> history.update { (it + old).takeLast(MAX_UNDO) } }
        }
    }

    fun undo() {
        val previous = history.value.lastOrNull() ?: return
        history.update { it.dropLast(1) }
        viewModelScope.launch { settingsRepository.updateCorners { previous } }
    }

    private companion object {
        const val SONG_POOL = 24
        const val MAX_UNDO = 30
        val WhileShown = SharingStarted.WhileSubscribed(5_000)
    }
}

internal const val PREVIEW_SONGS = 3

/** One song per cover, so an album added as a whole doesn't fill the preview with the same picture. */
internal fun previewSongs(playing: Song?, recent: List<Song>): List<Song> =
    (listOfNotNull(playing) + recent.filter { it.artworkUri != null })
        .distinctBy { it.artworkUri ?: it.id }
        .take(PREVIEW_SONGS)
