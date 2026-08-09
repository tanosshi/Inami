package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.ArtworkColorRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AlbumColorViewModel @Inject constructor(
    private val artworkColors: ArtworkColorRepository,
    playerController: PlayerController,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    val albumSeed: StateFlow<Long?> =
        combine(
            playerController.state.map { it.currentSong?.artworkUri }.distinctUntilChanged(),
            settingsRepository.observeSettings().map { it.syncThemeToAlbum }.distinctUntilChanged(),
        ) { artworkUri, enabled -> if (enabled) artworkUri else null }
            .distinctUntilChanged()
            .mapLatest(artworkColors::colorFor)
            .catch { emit(null) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
