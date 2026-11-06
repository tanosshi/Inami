package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** How the Classic player is dressed; every value has a direct, visible counterpart on screen. */
@Serializable
data class ClassicPlayerStyle(
    val colors: ClassicPlayerColors = ClassicPlayerColors.ALBUM,
    val controls: ClassicPlayerControls = ClassicPlayerControls.GROUPED,
    val trackButton: ClassicTrackButton = ClassicTrackButton.ADD_TO_PLAYLIST,
    val waveWhilePaused: Boolean = false,
)

@Serializable
enum class ClassicPlayerColors(val label: String) {
    /** Blurred cover behind everything, controls in the cover's colours. */
    ALBUM("Album"),

    /** Flat dark surface; the play button turns light while paused. */
    NEUTRAL("Neutral"),
}

@Serializable
enum class ClassicPlayerControls(val label: String) {
    /** Shuffle and previous, play, next and repeat: two pills around the play button. */
    GROUPED("Grouped"),

    /** Previous, play and next as three separate round buttons. */
    SEPARATE("Separate"),
}

@Serializable
enum class ClassicTrackButton(val label: String) {
    ADD_TO_PLAYLIST("Add to playlist"),
    LIKE("Like"),
}
