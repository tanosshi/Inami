package com.tanos.inami.ambience

import com.tanos.inami.model.AmbienceSound
import kotlinx.coroutines.flow.StateFlow

enum class AmbienceStatus { STOPPED, PLAYING, PAUSED, HELD }

enum class AmbienceHoldReason { MEDIA, CALL }

data class AmbienceState(
    val sound: AmbienceSound = AmbienceSound.RAIN,
    val status: AmbienceStatus = AmbienceStatus.STOPPED,
    val holdReason: AmbienceHoldReason? = null,
    val withMedia: Boolean = false,
    val timerEndsAtMs: Long? = null,
    val blockedByDirectOutput: Boolean = false,
) {
    /** Playing, or waiting to resume by itself after a call or other media. */
    val isOn: Boolean get() = status == AmbienceStatus.PLAYING || status == AmbienceStatus.HELD
}

interface AmbienceController {
    val state: StateFlow<AmbienceState>

    /** False when Android refused to start playback from the background; open the app and retry there. */
    fun play(sound: AmbienceSound? = null): Boolean

    fun pause()

    fun stop()

    /** Plays or stops; false when playing needs the app open first (Android refused a background start). */
    fun toggleOrOpen(): Boolean

    fun select(sound: AmbienceSound)

    fun setVolume(percent: Int)

    fun setVolumeWithMedia(percent: Int)

    fun startTimer(durationMs: Long)

    fun cancelTimer()
}
