package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class ReverbSpace { OFF, ROOM, HALL, CATHEDRAL }

/** Changes to the sound that go on top of the equalizer. The default leaves every sample as it is. */
@Serializable
data class SoundShape(
    val bassPercent: Int = 0,
    val reverb: ReverbSpace = ReverbSpace.OFF,
    val reverbPercent: Int = DEFAULT_REVERB_PERCENT,
    /** -100 is left only, 100 is right only. */
    val balance: Int = 0,
    val mono: Boolean = false,
) {
    val isNeutral: Boolean get() = bassPercent == 0 && (reverb == ReverbSpace.OFF || reverbPercent == 0) && balance == 0 && !mono

    fun sanitized() = copy(
        bassPercent = bassPercent.coerceIn(0, 100),
        reverbPercent = reverbPercent.coerceIn(0, 100),
        balance = balance.coerceIn(-100, 100),
    )

    companion object {
        const val DEFAULT_REVERB_PERCENT = 40
    }
}
