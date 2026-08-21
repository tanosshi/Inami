package com.tanos.inami.feature.profile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.CommentsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.TrackComment
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CommentsViewModel @Inject constructor(
    private val commentsRepository: CommentsRepository,
    private val playerController: PlayerController,
) : ViewModel() {

    private val trackId = MutableStateFlow<Long?>(null)

    private val effectiveTrackId: StateFlow<Long?> =
        combine(trackId, playerController.state) { explicit, state ->
            explicit ?: state.currentSong?.id
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null,
        )

    private val comments: StateFlow<List<TrackComment>> =
        effectiveTrackId
            .flatMapLatest { id ->
                if (id == null) flowOf(emptyList()) else commentsRepository.observeComments(id)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList(),
            )

    val uiState: StateFlow<CommentsUiState> =
        combine(comments, playerController.state, playerController.positionState, effectiveTrackId) {
                list, playback, position, id ->
            CommentsUiState(
                trackId = id,
                comments = list,
                positionMs = position.positionMs,
                durationMs = playback.durationMs.coerceAtLeast(1L),
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = CommentsUiState(),
        )

    fun bindTrack(id: Long) {
        trackId.value = id
    }

    /* Add a comment anchored to the live player position. [author] defaults to the local display name; comments never leave the device with the default backend. */
    fun addCommentAtCurrentPosition(body: String, author: String = LOCAL_AUTHOR) {
        val id = effectiveTrackId.value ?: return
        if (body.isBlank()) return
        val position = playerController.positionState.value.positionMs
        viewModelScope.launch {
            commentsRepository.addComment(
                trackId = id,
                positionMs = position,
                author = author,
                body = body.trim(),
            )
        }
    }

    fun addCommentAt(positionMs: Long, body: String, author: String = LOCAL_AUTHOR) {
        val id = effectiveTrackId.value ?: return
        if (body.isBlank()) return
        viewModelScope.launch {
            commentsRepository.addComment(
                trackId = id,
                positionMs = positionMs,
                author = author,
                body = body.trim(),
            )
        }
    }

    fun deleteComment(commentId: Long) {
        viewModelScope.launch { commentsRepository.deleteComment(commentId) }
    }

    fun seekTo(positionMs: Long) {
        viewModelScope.launch { playerController.seekTo(positionMs) }
    }

    fun syncNow() {
        viewModelScope.launch { commentsRepository.syncNow() }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val LOCAL_AUTHOR = "You"
    }
}

data class CommentsUiState(
    val trackId: Long? = null,
    val comments: List<TrackComment> = emptyList(),
    val positionMs: Long = 0L,
    val durationMs: Long = 1L,
)
