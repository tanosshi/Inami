package com.tanos.inami.feature.profile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RecCandidate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GenreRecsViewModel @Inject constructor(
    private val recommendationRepository: RecommendationRepository,
    private val playerController: PlayerController,
) : ViewModel() {

    private val recs: StateFlow<List<RecCandidate>> =
        recommendationRepository.observeRecommendations()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList(),
            )

    private val boredSignal = MutableStateFlow(BoredSignal.NONE)

    val uiState: StateFlow<GenreRecsUiState> =
        combine(recs, boredSignal) { candidates, bored ->
            GenreRecsUiState(
                candidates = candidates,
                boredSignal = bored,
                isLoading = false,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = GenreRecsUiState(isLoading = true),
        )

    val nowPlayingTrackId: StateFlow<Long?> =
        playerController.state
            .map { it.currentSong?.id?.takeIf { _ -> it.isPlaying } }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = null,
            )

    fun play(candidate: RecCandidate) {
        val all = recs.value
        val startIndex = all.indexOfFirst { it.trackId == candidate.trackId }.coerceAtLeast(0)
        val queue = (all.takeIf { it.isNotEmpty() } ?: listOf(candidate)).map { it.toMediaItemSpec() }
        viewModelScope.launch {
            playerController.setQueue(queue, startIndex)
            playerController.play()
        }
    }

    fun togglePlayPause() {
        viewModelScope.launch {
            if (playerController.state.value.isPlaying) playerController.pause() else playerController.play()
        }
    }

    fun onPlayerSignals(skipsInRow: Int, idleMs: Long, sameTrackRepeats: Int, pausedMs: Long) {
        boredSignal.value = recommendationRepository.evaluateBored(
            skipsInRow = skipsInRow,
            idleMs = idleMs,
            sameTrackRepeats = sameTrackRepeats,
            pausedMs = pausedMs,
        )
    }

    fun dismissBored() {
        boredSignal.value = BoredSignal.NONE
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

data class GenreRecsUiState(
    val candidates: List<RecCandidate> = emptyList(),
    val boredSignal: BoredSignal = BoredSignal.NONE,
    val isLoading: Boolean = false,
)

internal fun RecCandidate.toMediaItemSpec(): MediaItemSpec =
    MediaItemSpec(
        // TODO: RecCandidate carries only trackId (MediaStore _id) + artwork — it has no
        //  playable source URI. The shared PlayerController must resolve the MediaStore content URI
        id = trackId.toString(),
        uri = "content://media/external/audio/media/$trackId",
        title = title,
        artist = artist,
        artworkUri = artworkUri,
    )
