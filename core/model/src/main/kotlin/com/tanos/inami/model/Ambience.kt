package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class AmbienceSound(val label: String, val assetFolder: String, val noiseFile: String? = null) {
    RAIN("Rain", "rain"),
    OCEAN("Ocean", "ocean"),
    STREAM("Stream", "stream"),
    WHITE_NOISE("White noise", "noise", "white.opus"),
    PINK_NOISE("Pink noise", "noise", "pink.opus"),
    BROWN_NOISE("Brown noise", "noise", "brown.opus"),
    ;

    val isNoise: Boolean get() = noiseFile != null
}

@Serializable
data class AmbienceSettings(
    val sound: AmbienceSound = AmbienceSound.RAIN,
    val volumePercent: Int = 70,
    val keepPlayingWithMedia: Boolean = true,
    val volumeWithMediaPercent: Int = 35,
    val stopWhenLocked: Boolean = false,
    val mediaCard: Boolean = true,
    /** Null until someone decides; see [AppSettings.ambienceInPlayer]. */
    val showInPlayer: Boolean? = null,
    val playerPosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    val tilePromptShown: Boolean = false,
)
