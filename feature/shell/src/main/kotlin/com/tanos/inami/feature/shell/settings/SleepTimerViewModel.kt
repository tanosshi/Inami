package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import com.tanos.inami.playback.SleepTimerController
import com.tanos.inami.playback.SleepTimerState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class SleepTimerViewModel @Inject constructor(
    private val controller: SleepTimerController,
) : ViewModel() {

    val state: StateFlow<SleepTimerState> = controller.state

    fun start(durationMs: Long) = controller.start(durationMs, fadeOut = true)

    fun startEndOfTrack() = controller.startEndOfTrack()

    fun extend(extraMs: Long) = controller.extend(extraMs)

    fun pause() = controller.pause()

    fun resume() = controller.resume()

    fun cancel() = controller.cancel()
}
