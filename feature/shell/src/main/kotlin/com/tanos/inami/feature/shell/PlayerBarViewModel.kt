package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.FreshMixPrompt
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.network.StreamingRepair
import com.tanos.inami.network.StreamingRepairState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull
import com.tanos.inami.designsystem.component.NowPlayingInfo

private const val COMMENTS_PRELOAD_DELAY_MS = 5_000L

@HiltViewModel
class PlayerBarViewModel @Inject constructor(
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
    private val metadataRepository: MetadataRepository,
    repair: Optional<StreamingRepair>,
) : ViewModel() {

    val repair: StateFlow<StreamingRepairState> = repair.getOrNull()?.state ?: MutableStateFlow(StreamingRepairState())

    val state: StateFlow<PlaybackState> = playerController.state

    val positionState: StateFlow<PlaybackPositionState> = playerController.positionState

    val nowPlaying: StateFlow<NowPlayingInfo> = state
        .map { NowPlayingInfo(songId = it.currentSong?.id, isPlaying = it.isPlaying) }
        .distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            NowPlayingInfo(state.value.currentSong?.id, state.value.isPlaying),
        )

    /** Called once the first frame is out: binding the session creates the playback service in this process. */
    fun connect() = playerController.connect()

    private var preloadedCommentsSongId: Long? = null

    init {
        viewModelScope.launch {
            val playbackTarget = state
                .map { Triple(it.currentSong, it.currentIndex, it.isPlaying) }
                .distinctUntilChanged()
            val commentsEnabled = settingsRepository.observeSettings()
                .map { settings ->
                    settings.playerCommentButtonEnabled &&
                        settings.networking.fetchesCommentsAhead &&
                        (
                            settings.metadataEnricherOptions.any {
                                it.name.startsWith("COMMENTS_")
                            } ||
                                settings.customMetadataProviders.any {
                                    it.enabled && it.category == CustomProviderCategory.COMMENTS
                                }
                            )
                }
                .distinctUntilChanged()

            combine(playbackTarget, commentsEnabled) { playback, enabled ->
                playback.takeIf { enabled && playback.third && playback.first != null }
            }.collectLatest { target ->
                val song: Song = target?.first ?: return@collectLatest
                if (song.id == preloadedCommentsSongId) return@collectLatest
                delay(COMMENTS_PRELOAD_DELAY_MS)
                try {
                    metadataRepository.fetchComments(
                        songId = song.id,
                        artist = song.artist,
                        title = song.title,
                        sourceUrl = song.streamSourceUrl,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Preloading is best effort.
                }
                preloadedCommentsSongId = song.id
            }
        }
    }

    val hasCurrentSong: StateFlow<Boolean> = state
        .map { it.currentSong != null }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = state.value.currentSong != null,
        )

    fun playPause() {
        if (state.value.isPlaying) playerController.pause() else playerController.play()
    }

    fun consumeNotice() = playerController.consumePlaybackNotice()

    val freshMixPrompt: StateFlow<FreshMixPrompt> = state
        .map { it.freshMixPrompt }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), state.value.freshMixPrompt)

    fun dismissFreshMix() = playerController.dismissFreshMix()

    fun setFreshMixSurfaceVisible(visible: Boolean) = playerController.setFreshMixSurfaceVisible(visible)

    fun skipNext() = playerController.skipToNext()

    fun retryCurrent() = playerController.retryCurrent()

    fun skipPrevious() = playerController.skipToPrevious()

    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs.coerceAtLeast(0L))
}
