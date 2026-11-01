package com.tanos.inami.playback.headgesture

import com.tanos.inami.model.HeadGesturePreset
import com.tanos.inami.model.HeadMotion
import kotlin.math.max
import kotlin.math.min

/**
 * Real-time recogniser for head gestures, fed head-frame orientations (head → world).
 *
 * Each template watches its own axis. An excursion starts when the rotation since the resting pose
 * passes the trigger inside the template's cone and ends when it falls back under [Params.backDegrees];
 * holding longer than [Params.maxExcursionMs] is a pose, not a gesture. Excursions closer than
 * [Params.pairGapMs] form a burst, and a burst fires once it has been quiet long enough: [Params.quietMs]
 * after reaching the template's count, so a rhythmic head-bop that keeps going never matches. Timers run
 * on the clock through [tick], because samples drop to about 1/s while the head is still.
 */
/**
 * Tilts and nods in the user's recording carry a 30–50° turn about the head's own up axis (people turn
 * a little toward the shoulder they tilt to), and the amount differs per side. Matching them with that
 * component dropped keeps tilt and nod axes stable; turns keep all three components.
 */
object GestureSpace {
    fun project(rotation: Vec3, ignoresTurn: Boolean): Vec3 =
        if (ignoresTurn) Vec3(rotation.x, 0.0, rotation.z) else rotation
}

val HeadMotion.ignoresTurn: Boolean get() = this != HeadMotion.TURN_RIGHT && this != HeadMotion.TURN_LEFT

class HeadGestureDetector(templates: List<Template>, private val params: Params = Params()) {

    /** With [ignoresTurn] the head's own turn is dropped before matching (see [GestureSpace]). */
    data class Template(
        val id: String,
        val axis: Vec3,
        val repetitions: Int,
        val triggerDegrees: Double,
        val coneDegrees: Double,
        val ignoresTurn: Boolean = true,
    )

    data class Params(
        val backDegrees: Double = 6.0,
        val restSpeedDegrees: Double = 25.0,
        val maxExcursionMs: Long = 1_000,
        val pairGapMs: Long = 1_300,
        val quietMs: Long = 700,
        val cooldownMs: Long = 1_500,
        /** With the snap check on, a move only counts if the head turned this fast (deg/s, all axes) during it. */
        val snapSpeedDegrees: Double? = null,
    )

    private class Tracker(val template: Template, val waitAfterMatchMs: Long) {
        var neutral: Quaternion? = null
        var out = false
        var outStartMs = 0L
        var burstCount = 0
        var burstEndMs = 0L
        var burstBroken = false
        var along = 0.0
        var peakSpeed = 0.0
    }

    private val trackers: List<Tracker>
    private var previous: Quaternion? = null
    private var previousMs = 0L
    private var cooldownUntilMs = Long.MIN_VALUE

    init {
        val shrunk = separateCones(templates)
        trackers = shrunk.map { template ->
            // A gesture that is the start of a longer one on the same axis waits for the longer one to rule itself out.
            val longerSibling = shrunk.any {
                it !== template && it.repetitions > template.repetitions &&
                    angleBetween(it.axis, template.axis).toDegrees() < SAME_AXIS_DEGREES
            }
            Tracker(template, if (longerSibling) params.pairGapMs else params.quietMs)
        }
    }

    /** How far the head currently is along each template's axis, in degrees; for live UI only. */
    fun alongDegrees(id: String): Double = trackers.firstOrNull { it.template.id == id }?.along ?: 0.0

    fun reset() {
        previous = null
        trackers.forEach { tracker ->
            tracker.neutral = null
            tracker.out = false
            clearBurst(tracker)
        }
    }

    /** Returns the id of a gesture that completed, if any. */
    fun onSample(timeMs: Long, head: Quaternion): String? {
        val fired = tick(timeMs)
        val last = previous
        val speed = if (last == null) 0.0 else {
            val dt = (timeMs - previousMs).coerceAtLeast(1L)
            angleBetween(last, head).toDegrees() / (dt / 1000.0)
        }
        previous = head
        previousMs = timeMs
        trackers.forEach { update(it, timeMs, head, speed) }
        return fired
    }

    /** Fires bursts that have been quiet long enough; call every ~50–100 ms. */
    fun tick(nowMs: Long): String? {
        var fired: Tracker? = null
        trackers.forEach { tracker ->
            if (tracker.burstCount == 0) return@forEach
            val wait = if (tracker.burstCount < tracker.template.repetitions) params.pairGapMs else tracker.waitAfterMatchMs
            val extending = tracker.out && tracker.outStartMs - tracker.burstEndMs <= wait
            if (extending || nowMs - tracker.burstEndMs <= wait) return@forEach
            val matched = !tracker.burstBroken && tracker.burstCount == tracker.template.repetitions
            clearBurst(tracker)
            if (matched && nowMs >= cooldownUntilMs) {
                val best = fired
                if (best == null || tracker.template.repetitions > best.template.repetitions) fired = tracker
            }
        }
        val winner = fired ?: return null
        cooldownUntilMs = nowMs + params.cooldownMs
        trackers.forEach(::clearBurst)
        return winner.template.id
    }

    private fun update(tracker: Tracker, timeMs: Long, head: Quaternion, speed: Double) {
        val neutral = tracker.neutral ?: run {
            tracker.neutral = head
            return
        }
        val template = tracker.template
        val rotation = GestureSpace.project((neutral.conjugate() * head).rotationVector(), template.ignoresTurn)
        val along = (rotation dot template.axis).toDegrees()
        tracker.along = along
        if (!tracker.out) {
            val inCone = rotation.length > 0 && angleBetween(rotation, template.axis).toDegrees() <= template.coneDegrees
            if (along >= template.triggerDegrees && inCone) {
                tracker.out = true
                tracker.outStartMs = timeMs
                tracker.peakSpeed = speed
            } else if (speed < params.restSpeedDegrees) {
                tracker.neutral = head
            }
            return
        }
        tracker.peakSpeed = max(tracker.peakSpeed, speed)
        val length = timeMs - tracker.outStartMs
        // Small sensitive triggers need a return point below them, or a light flick never "comes back".
        val back = min(params.backDegrees, template.triggerDegrees * BACK_SHARE)
        if (along <= back) {
            tracker.out = false
            tracker.neutral = head
            val snapped = params.snapSpeedDegrees?.let { tracker.peakSpeed >= it } ?: true
            when {
                length > params.maxExcursionMs -> breakBurst(tracker, timeMs)
                snapped -> onExcursion(tracker, tracker.outStartMs, timeMs)
            }
        } else if (length > params.maxExcursionMs) {
            tracker.out = false
            tracker.neutral = head
            breakBurst(tracker, timeMs)
        }
    }

    private fun onExcursion(tracker: Tracker, startMs: Long, endMs: Long) {
        if (tracker.burstCount > 0 && startMs - tracker.burstEndMs > params.pairGapMs) clearBurst(tracker)
        tracker.burstCount++
        tracker.burstEndMs = endMs
        if (tracker.burstCount > tracker.template.repetitions) tracker.burstBroken = true
    }

    /** A held pose spoils the burst it belongs to, and still has to go quiet before a new one counts. */
    private fun breakBurst(tracker: Tracker, endMs: Long) {
        tracker.burstCount = max(tracker.burstCount, 1)
        tracker.burstBroken = true
        tracker.burstEndMs = endMs
    }

    private fun clearBurst(tracker: Tracker) {
        tracker.burstCount = 0
        tracker.burstBroken = false
    }

    companion object {
        const val RECORDED_CONE_DEGREES = 40.0
        const val BUILT_IN_CONE_DEGREES = 45.0
        private const val SAME_AXIS_DEGREES = 10.0
        private const val BACK_SHARE = 0.45

        /** Snap check speed: a real flick passes 150–300°/s, leaning and slow drifting stay far below. */
        const val SNAP_SPEED_DEGREES = 80.0

        /** Template for [preset] at the user's sensitivity; built-in presets get a wider cone. */
        fun template(preset: HeadGesturePreset, sensitivity: Float): Template = Template(
            id = preset.id,
            axis = GestureSpace.project(Vec3(preset.axis.x, preset.axis.y, preset.axis.z), preset.motion.ignoresTurn).normalized(),
            repetitions = preset.repetitions,
            triggerDegrees = HeadGestureSensitivity.triggerDegrees(sensitivity, preset.peakDegrees),
            coneDegrees = if (preset.scans > 0) RECORDED_CONE_DEGREES else BUILT_IN_CONE_DEGREES,
            ignoresTurn = preset.motion.ignoresTurn,
        )

        /** Shrinks the cones of templates on different axes until they can't both claim one move. */
        fun separateCones(templates: List<Template>): List<Template> = templates.map { template ->
            var cone = template.coneDegrees
            templates.forEach { other ->
                if (other === template) return@forEach
                val apart = angleBetween(template.axis, other.axis).toDegrees()
                if (apart >= SAME_AXIS_DEGREES && apart < template.coneDegrees + other.coneDegrees) {
                    cone = min(cone, apart / 2)
                }
            }
            template.copy(coneDegrees = cone)
        }

        /** True when two presets sit on axes close enough that their cones had to shrink. */
        fun overlaps(a: HeadGesturePreset, b: HeadGesturePreset): Boolean {
            val apart = angleBetween(
                Vec3(a.axis.x, a.axis.y, a.axis.z),
                Vec3(b.axis.x, b.axis.y, b.axis.z),
            ).toDegrees()
            val cones = (if (a.scans > 0) RECORDED_CONE_DEGREES else BUILT_IN_CONE_DEGREES) +
                (if (b.scans > 0) RECORDED_CONE_DEGREES else BUILT_IN_CONE_DEGREES)
            return apart >= SAME_AXIS_DEGREES && apart < cones
        }
    }
}
