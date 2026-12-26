package com.tanos.inami.feature.player

import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.ArtworkColorRepository
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.playback.audio.AndroidOutputRoute
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import com.tanos.inami.playback.audio.AudioPipelineMonitor
import com.tanos.inami.playback.audio.SourceStage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerAppearanceViewModel @Inject constructor(
    playerController: PlayerController,
    settingsRepository: SettingsRepository,
    private val artworkColors: ArtworkColorRepository,
    private val musicRepository: MusicRepository,
    pipelineMonitor: AudioPipelineMonitor,
    routeMonitor: AndroidOutputRouteMonitor,
) : ViewModel() {

    private val style = settingsRepository.observeSettings()
        .map { it.playerStyle }
        .distinctUntilChanged()

    private val currentSong = playerController.state
        .map { it.currentSong }
        .distinctUntilChanged()

    // Per-song state is eager so reopening the player never shows the previous song's palette or badge.
    val palette: StateFlow<ArtworkPalette?> =
        combine(currentSong.map { it?.artworkUri }, style.map { it.needsPalette }) { uri, needed -> uri.takeIf { needed } }
            .distinctUntilChanged()
            .mapLatest(artworkColors::paletteFor)
            .catch { emit(null) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val previewPalette: StateFlow<ArtworkPalette?> =
        currentSong.map { it?.artworkUri }
            .distinctUntilChanged()
            .mapLatest(artworkColors::paletteFor)
            .catch { emit(null) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private var librarySample: String? = null

    val sampleArtworkUri: StateFlow<String?> =
        currentSong.map { it?.artworkUri }
            .distinctUntilChanged()
            .mapLatest { playing ->
                playing ?: librarySample ?: runCatching { musicRepository.sampleArtworkUri() }.getOrNull()
                    .also { librarySample = it }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val samplePalette: StateFlow<ArtworkPalette?> =
        sampleArtworkUri
            .mapLatest { uri -> uri?.let { artworkColors.paletteFor(it) } }
            .catch { emit(null) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val audioQuality: StateFlow<AudioQuality?> =
        style.map { if (it.qualityBadge == QualityBadgeStyle.HIDDEN) null else it.qualityBadgeSource }
            .distinctUntilChanged()
            .flatMapLatest { showOrigin ->
                if (showOrigin == null) {
                    flowOf(null)
                } else {
                    combine(currentSong, pipelineMonitor.snapshot.map { it.source }.distinctUntilChanged()) { song, playing ->
                        song?.let {
                            val source = playing.takeIf { it.songId == null || it.songId == song.id } ?: SourceStage()
                            AudioQuality.resolve(
                                song = it,
                                codec = source.codec,
                                sampleRateHz = source.sampleRateHz,
                                bitsPerSample = source.bitsPerSample,
                                bitrate = source.bitrate,
                                dsdRateHz = source.dsdRateHz,
                                showOrigin = showOrigin,
                            )
                        }
                    }
                }
            }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val outputRoute: StateFlow<AndroidOutputRoute?> =
        style.map { it.showOutputDevice }
            .distinctUntilChanged()
            .flatMapLatest { needed -> if (needed) routeMonitor.path.map { it.route } else flowOf(null) }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
