package com.tanos.inami.data

import kotlinx.coroutines.flow.StateFlow

/** Lets playback offer an Ambience button in the music notification without depending on the Ambience module. */
interface AmbienceToggle {
    val isOn: StateFlow<Boolean>

    fun toggle()

    /** Switches to the next sound and starts Ambience if it was off. */
    fun nextSound()
}
