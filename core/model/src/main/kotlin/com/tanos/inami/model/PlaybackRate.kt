package com.tanos.inami.model

import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** How fast and how high songs play. [linked] ties the pitch to the speed, like a record on a turntable. */
@Serializable
data class PlaybackRate(
    val speed: Float = 1f,
    val semitones: Int = 0,
    val linked: Boolean = false,
) {
    val pitch: Float get() = if (linked) speed else 2f.pow(semitones / SEMITONES_PER_OCTAVE)

    val isNormal: Boolean get() = speed == 1f && pitch == 1f

    /** Kept to steps of [SPEED_STEP], so normal speed is always exactly 1. */
    fun withSpeed(value: Float): PlaybackRate =
        copy(speed = ((value / SPEED_STEP).roundToInt() / STEPS_PER_UNIT).coerceIn(SpeedRange))

    fun withSemitones(value: Int): PlaybackRate = copy(semitones = value.coerceIn(SemitoneRange))

    fun playedDurationMs(durationMs: Long): Long = (durationMs / speed).toLong()

    companion object {
        const val SPEED_STEP = 0.05f
        val SpeedRange = 0.25f..4f
        val SemitoneRange = -12..12

        private const val STEPS_PER_UNIT = 20f
        private const val SEMITONES_PER_OCTAVE = 12f

        /** Half and double speed sit equally far from normal on this scale. */
        fun octavesOf(speed: Float): Float = log2(speed)

        fun speedAt(octaves: Float): Float = 2f.pow(octaves)

        /** Whatever a file or an older version stored, back inside the ranges. */
        fun of(speed: Float?, semitones: Int?, linked: Boolean?): PlaybackRate =
            PlaybackRate(linked = linked ?: false)
                .withSpeed(speed?.takeIf(Float::isFinite) ?: 1f)
                .withSemitones(semitones ?: 0)
    }
}
