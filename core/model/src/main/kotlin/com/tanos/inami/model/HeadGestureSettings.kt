package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** Head gestures with Galaxy Buds: the chosen buds, how they sit in the user's ears and the gestures. */
@Serializable
data class HeadGestureSettings(
    val enabled: Boolean = false,
    val budsAddress: String? = null,
    val budsName: String? = null,
    /** The bud's orientation in the head frame from the last sync, i.e. the fit; side unknown before [fits] existed. */
    val budToHead: StoredQuaternion? = null,
    /**
     * Fit per earbud. The buds stream head data from whichever bud is primary, and the two sensors
     * are mirror images, so one bud's fit is wrong for the other.
     */
    val fits: Map<BudSide, StoredQuaternion> = emptyMap(),
    val syncedAtMs: Long? = null,
    /** 0 = Feather (tiny moves count) … 1 = Precise (needs a big move); 0.5 is Balanced. */
    val sensitivity: Float = 0.5f,
    /** Only quick moves count: slow leaning and drifting never trigger, whatever the angle. */
    val snapCheck: Boolean = false,
    /** 0 = Quick (1 s per move) … 1 = Unhurried (3 s); how long a move may take before it stops counting. */
    val moveTime: Float = 0f,
    val connectionWarningDismissed: Boolean = false,
    val gestures: List<HeadGesturePreset> = HeadGesturePresets.DEFAULTS,
    val vibrateOnGesture: Boolean = true,
) {
    val hasActiveGesture: Boolean get() = gestures.any { it.enabled && it.action != HeadGestureAction.NONE }
}

@Serializable
enum class BudSide { LEFT, RIGHT }

@Serializable
data class StoredQuaternion(val x: Double, val y: Double, val z: Double, val w: Double)

@Serializable
data class StoredVector(val x: Double, val y: Double, val z: Double)

/** The basic head moves. Each has a fixed rotation axis in the head frame (+X right ear, +Y up, +Z back). */
@Serializable
enum class HeadMotion(val label: String, val axis: StoredVector) {
    TILT_RIGHT("Tilt right", StoredVector(0.0, 0.0, -1.0)),
    TILT_LEFT("Tilt left", StoredVector(0.0, 0.0, 1.0)),
    NOD("Nod", StoredVector(-1.0, 0.0, 0.0)),
    LOOK_UP("Look up", StoredVector(1.0, 0.0, 0.0)),
    TURN_RIGHT("Turn right", StoredVector(0.0, -1.0, 0.0)),
    TURN_LEFT("Turn left", StoredVector(0.0, 1.0, 0.0)),
}

@Serializable
enum class HeadGestureAction(val label: String) {
    NONE("Do nothing"),
    NEXT("Next song"),
    PREVIOUS("Previous song"),
    PLAY_PAUSE("Play / pause"),
    RESTART_SONG("Restart song"),
    SEEK_FORWARD("Skip ahead 10 s"),
    SEEK_BACK("Skip back 10 s"),
    TOGGLE_FAVORITE("Like song"),
    TOGGLE_SHUFFLE("Shuffle on / off"),
    CYCLE_REPEAT("Repeat mode"),
    VOLUME_UP("Volume up"),
    VOLUME_DOWN("Volume down"),
    TOGGLE_AMBIENCE("Ambience on / off"),
    NEXT_AMBIENCE_SOUND("Next ambience sound"),
    SLEEP_TIMER("Sleep timer 30 min"),
}

/**
 * One gesture: [repetitions] quick moves about [axis] (head frame, unit length). Built-in presets
 * start from the motion's ideal axis; every recorded scan refines [axis] and [peakDegrees].
 */
@Serializable
data class HeadGesturePreset(
    val id: String,
    val motion: HeadMotion,
    val repetitions: Int,
    val axis: StoredVector = motion.axis,
    val peakDegrees: Double = HeadGesturePresets.TYPICAL_PEAK_DEGREES,
    val scans: Int = 0,
    val action: HeadGestureAction = HeadGestureAction.NONE,
    val enabled: Boolean = true,
) {
    val name: String
        get() = when (repetitions) {
            1 -> motion.label
            2 -> "Double ${motion.label.lowercase()}"
            else -> "Triple ${motion.label.lowercase()}"
        }
}

object HeadGesturePresets {
    const val TYPICAL_PEAK_DEGREES: Double = 34.0
    const val MAX_REPETITIONS: Int = 3

    val DEFAULTS: List<HeadGesturePreset> = listOf(
        HeadGesturePreset(
            id = "default-tilt-right",
            motion = HeadMotion.TILT_RIGHT,
            repetitions = 2,
            action = HeadGestureAction.NEXT,
        ),
        HeadGesturePreset(
            id = "default-tilt-left",
            motion = HeadMotion.TILT_LEFT,
            repetitions = 2,
            action = HeadGestureAction.PREVIOUS,
        ),
    )
}
