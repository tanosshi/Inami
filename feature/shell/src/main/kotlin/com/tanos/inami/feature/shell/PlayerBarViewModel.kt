package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.PlaybackState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class PlayerBarViewModel @Inject constructor(
    private val playerController: PlayerController,
) : ViewModel() {

    val state: StateFlow<PlaybackState> = playerController.state

    fun playPause() {
        if (state.value.isPlaying) playerController.pause() else playerController.play()
    }

    fun skipNext() = playerController.skipToNext()

    fun skipPrevious() = playerController.skipToPrevious()
}
