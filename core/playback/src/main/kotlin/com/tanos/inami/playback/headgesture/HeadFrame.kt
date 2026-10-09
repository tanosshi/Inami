package com.tanos.inami.playback.headgesture

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * The buds report the world's orientation in the bud frame (world → bud) in a gravity-aligned frame
 * whose +X points up; the heading is arbitrary and drifts. Verified on a Buds4 Pro: head turns spin
 * about world X within a few degrees whatever the head pose, nods and tilts stay horizontal, and a
 * chin-down nod puts the right tilt on +forward with plain right-handed math. Samples are inverted to
 * bud → world and turned so up becomes +Y here and nowhere else.
 */
object BudsWorldFrame {
    val UP: Vec3 = Vec3.UNIT_Y

    /** Rotates the buds' X-up world onto a Y-up one (+90° about Z). */
    private val X_UP_TO_Y_UP = Quaternion.fromAxisAngle(Vec3.UNIT_Z, Math.PI / 2)

    fun fromBuds(raw: Quaternion): Quaternion = (X_UP_TO_Y_UP * raw.conjugate()).normalized()
}

/** Head rotation from neutral in degrees: Turn right, Nod chin-down and Tilt right are positive. */
data class HeadAngles(val turn: Double, val nod: Double, val tilt: Double) {
    companion object {
        val ZERO = HeadAngles(0.0, 0.0, 0.0)
    }
}

/**
 * Head frame (right-handed): +X toward the right ear, +Y up, +Z out the back of the head, so the face
 * looks along −Z. `budToHead` is the bud's orientation in that frame, which is also the fit.
 */
object HeadFrame {

    /**
     * A Buds4 Pro fit synced from the user's recording. Used before the first sync so the avatar
     * already moves the right way; a sync replaces it with the real fit.
     */
    val TYPICAL_BUD_TO_HEAD: Quaternion = Quaternion(0.2153, -0.3186, -0.9221, 0.0431).normalized()

    /**
     * Builds `budToHead` from a still, upright, straight-ahead pose and the peak of a chin-down nod,
     * both world-frame bud orientations. Returns null when the nod axis isn't close to horizontal.
     */
    fun syncFromNod(neutral: Quaternion, nodPeak: Quaternion, maxElevationDegrees: Double = 35.0): Quaternion? {
        val nodAxis = (nodPeak * neutral.conjugate()).rotationVector()
        if (nodAxis.length < 1e-6) return null
        val up = BudsWorldFrame.UP
        val elevation = 90.0 - angleBetween(nodAxis, up).toDegrees()
        if (kotlin.math.abs(elevation) > maxElevationDegrees) return null
        // A chin-down nod turns about the left-ear axis; forward then follows from left × up.
        val left = (nodAxis - up * (nodAxis dot up)).normalized()
        val forward = left cross up
        val headToWorld = Quaternion.fromBasis(-left, up, -forward)
        return (headToWorld.conjugate() * neutral).normalized()
    }

    fun headOrientation(bud: Quaternion, budToHead: Quaternion): Quaternion = bud * budToHead.conjugate()

    /** World heading (radians about up) of a head orientation; 0 faces world −Z. */
    fun heading(head: Quaternion): Double {
        val forward = head.rotate(Vec3(0.0, 0.0, -1.0))
        return atan2(-forward.x, -forward.z)
    }

    fun yawRotation(radians: Double): Quaternion = Quaternion.fromAxisAngle(BudsWorldFrame.UP, radians)

    /** Head orientation relative to the neutral heading, i.e. what the avatar shows. */
    fun relativeToHeading(head: Quaternion, headingRadians: Double): Quaternion =
        yawRotation(-headingRadians) * head

    /** Intrinsic Y-X-Z decomposition of a head-frame rotation into Turn, Nod and Tilt. */
    fun decompose(relative: Quaternion): HeadAngles {
        val (x, y, z, w) = relative.normalized()
        val m02 = 2 * (x * z + w * y)
        val m22 = 1 - 2 * (x * x + y * y)
        val m12 = 2 * (y * z - w * x)
        val m10 = 2 * (x * y + w * z)
        val m11 = 1 - 2 * (x * x + z * z)
        val yaw = atan2(m02, m22)
        val pitch = asin((-m12).coerceIn(-1.0, 1.0))
        val roll = atan2(m10, m11)
        return HeadAngles(turn = -yaw.toDegrees(), nod = -pitch.toDegrees(), tilt = -roll.toDegrees())
    }

    fun compose(angles: HeadAngles): Quaternion =
        Quaternion.fromAxisAngle(Vec3.UNIT_Y, -angles.turn.toRadians()) *
            Quaternion.fromAxisAngle(Vec3.UNIT_X, -angles.nod.toRadians()) *
            Quaternion.fromAxisAngle(Vec3.UNIT_Z, -angles.tilt.toRadians())

    /** Converts a bud-frame rotation axis into the head frame. */
    fun budAxisToHead(axis: Vec3, budToHead: Quaternion): Vec3 = budToHead.rotate(axis)

    fun headAxisToBud(axis: Vec3, budToHead: Quaternion): Vec3 = budToHead.conjugate().rotate(axis)

    /** How far the buds have shifted in the ear between two syncs, in degrees. */
    fun fitChangeDegrees(recorded: Quaternion, current: Quaternion): Double =
        angleBetween(recorded, current).toDegrees()
}

/**
 * Turns world-frame bud samples into the avatar's head orientation. The neutral heading eases toward
 * the current one while the head rests upright, so the avatar keeps facing the user despite drift.
 */
class HeadPose(private var budToHead: Quaternion, private var headingRadians: Double) {
    private var lastHead: Quaternion? = null
    private var lastTimeMs = 0L
    private var restingSinceMs = -1L

    var relative: Quaternion = Quaternion.IDENTITY
        private set

    val angles: HeadAngles get() = HeadFrame.decompose(relative)

    fun update(timeMs: Long, bud: Quaternion): Quaternion {
        val head = HeadFrame.headOrientation(bud, budToHead)
        val previous = lastHead
        val dt = (timeMs - lastTimeMs).coerceAtLeast(1L)
        if (previous != null) {
            val speed = angleBetween(previous, head).toDegrees() / (dt / 1000.0)
            if (speed > RESTING_SPEED_DEGREES) restingSinceMs = -1L else if (restingSinceMs < 0) restingSinceMs = timeMs
        }
        relative = HeadFrame.relativeToHeading(head, headingRadians)
        val current = HeadFrame.decompose(relative)
        val upright = kotlin.math.abs(current.nod) < UPRIGHT_DEGREES && kotlin.math.abs(current.tilt) < UPRIGHT_DEGREES
        if (previous != null && restingSinceMs >= 0 && timeMs - restingSinceMs > RECENTER_AFTER_MS && upright) {
            val blend = 1 - exp(-dt / RECENTER_TIME_CONSTANT_MS)
            headingRadians = wrap(headingRadians + wrap(HeadFrame.heading(head) - headingRadians) * blend)
            relative = HeadFrame.relativeToHeading(head, headingRadians)
        }
        lastHead = head
        lastTimeMs = timeMs
        return relative
    }

    fun recenter() {
        lastHead?.let {
            headingRadians = HeadFrame.heading(it)
            relative = HeadFrame.relativeToHeading(it, headingRadians)
        }
    }

    fun resync(newBudToHead: Quaternion, newHeadingRadians: Double) {
        budToHead = newBudToHead
        headingRadians = newHeadingRadians
        lastHead = null
        restingSinceMs = -1L
        relative = Quaternion.IDENTITY
    }

    private fun wrap(radians: Double): Double = atan2(sin(radians), cos(radians))

    private companion object {
        const val RESTING_SPEED_DEGREES = 15.0
        const val UPRIGHT_DEGREES = 12.0
        const val RECENTER_AFTER_MS = 2_000L
        const val RECENTER_TIME_CONSTANT_MS = 3_000.0
    }
}
