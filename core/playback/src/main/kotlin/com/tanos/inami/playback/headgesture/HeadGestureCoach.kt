package com.tanos.inami.playback.headgesture

import com.tanos.inami.model.HeadGesturePreset
import com.tanos.inami.model.HeadMotion
import com.tanos.inami.model.StoredVector

/** One recorded take: head-frame orientations from the still pose before the move to the rest after it. */
data class GestureTake(val samples: List<TimedHead>)

data class TimedHead(val timeMs: Long, val head: Quaternion)

/** What one take showed. [axis] is unit length in the head frame; [bumps] counts the moves. */
data class TakeAnalysis(
    val verdict: TakeVerdict,
    val axis: Vec3,
    val peakDegrees: Double,
    val bumps: Int,
)

enum class TakeVerdict {
    GOOD,
    HICCUP,
    NO_MOVE,
    TOO_SMALL,
    WRONG_COUNT,
    TOO_SLOW,
    WRONG_DIRECTION,
    WANDERED,
}

/**
 * Judges recorded takes and turns the kept ones into a gesture. Thresholds follow the reference
 * recording: a bump is 0.5–0.6 s, a clean take peaks at 20–45°, and kept takes agree within ~15°.
 */
object HeadGestureCoach {
    const val MIN_PEAK_DEGREES = 10.0
    private const val MOVE_DEGREES = 6.0
    private const val MAX_GAP_MS = 400L
    private const val MIN_SAMPLES_PER_BUMP = 2
    private const val MAX_BUMP_MS = 1_200L
    private const val MAX_FROM_MOTION_DEGREES = 50.0
    private const val MAX_FROM_OTHERS_DEGREES = 25.0

    fun analyze(
        take: GestureTake,
        motion: HeadMotion,
        repetitions: Int,
        reference: Vec3? = null,
        timeScale: Double = 1.0,
    ): TakeAnalysis {
        val samples = take.samples
        if (samples.size < 2) return TakeAnalysis(TakeVerdict.NO_MOVE, motion.axisVec(), 0.0, 0)
        val neutral = samples.first().head
        val rotations = samples.map { GestureSpace.project((neutral.conjugate() * it.head).rotationVector(), motion.ignoresTurn) }
        val peakIndex = rotations.indices.maxBy { rotations[it].length }
        val peak = rotations[peakIndex].length.toDegrees()
        if (peak < MOVE_DEGREES) return TakeAnalysis(TakeVerdict.NO_MOVE, motion.axisVec(), peak, 0)

        val axis = meanAxis(rotations, rotations[peakIndex])
        val along = rotations.map { (it dot axis).toDegrees() }
        val bumps = bumps(samples, along, peak)
        val movingIndices = rotations.indices.filter { rotations[it].length.toDegrees() >= MOVE_DEGREES }
        // Samples slow to ~1/s once the head rests, so only gaps during the move mean a dropped link.
        val from = (movingIndices.first() - 1).coerceAtLeast(0)
        val to = (movingIndices.last() + 1).coerceAtMost(samples.lastIndex)
        val movingGaps = (from until to).map { samples[it + 1].timeMs - samples[it].timeMs }
        val verdict = when {
            movingIndices.size < MIN_SAMPLES_PER_BUMP * repetitions + 1 || movingGaps.any { it > MAX_GAP_MS } -> TakeVerdict.HICCUP
            peak < MIN_PEAK_DEGREES -> TakeVerdict.TOO_SMALL
            angleBetween(axis, motion.axisVec()).toDegrees() > MAX_FROM_MOTION_DEGREES -> TakeVerdict.WRONG_DIRECTION
            bumps.any { it.second - it.first > MAX_BUMP_MS * timeScale } -> TakeVerdict.TOO_SLOW
            bumps.size != repetitions -> TakeVerdict.WRONG_COUNT
            reference != null && angleBetween(axis, reference).toDegrees() > MAX_FROM_OTHERS_DEGREES -> TakeVerdict.WANDERED
            else -> TakeVerdict.GOOD
        }
        return TakeAnalysis(verdict, axis, peak, bumps.size)
    }

    /** Mean of kept take axes, or null if there are none. */
    fun meanOf(takes: List<TakeAnalysis>): Vec3? =
        takes.fold(Vec3.ZERO) { sum, take -> sum + take.axis }.normalized().takeIf { takes.isNotEmpty() && it.length > 0 }

    /**
     * Builds the gesture from kept takes, or refines [existing] with them. A built-in preset counts as
     * one take of its ideal axis, so the user's own scans quickly take over.
     */
    fun buildPreset(base: HeadGesturePreset, takes: List<TakeAnalysis>, existing: HeadGesturePreset? = null): HeadGesturePreset {
        require(takes.isNotEmpty())
        val prior = existing
        val priorWeight = prior?.scans?.coerceAtLeast(1) ?: 0
        val priorAxis = prior?.axis?.let { Vec3(it.x, it.y, it.z).normalized() }
        val axisSum = takes.fold(priorAxis?.times(priorWeight.toDouble()) ?: Vec3.ZERO) { sum, take -> sum + take.axis }
        val peaks = takes.map { it.peakDegrees }.sorted()
        val median = peaks[peaks.size / 2]
        val peak = if (prior == null) median else (prior.peakDegrees * priorWeight + median * takes.size) / (priorWeight + takes.size)
        val axis = axisSum.normalized()
        return base.copy(
            axis = StoredVector(axis.x, axis.y, axis.z),
            peakDegrees = peak,
            scans = (prior?.scans ?: 0) + takes.size,
        )
    }

    fun HeadMotion.axisVec(): Vec3 = Vec3(axis.x, axis.y, axis.z)

    fun HeadGesturePreset.axisVec(): Vec3 = Vec3(axis.x, axis.y, axis.z).normalized()

    /** Direction of the move: rotations past half the peak, signed toward the peak and weighted by size. */
    private fun meanAxis(rotations: List<Vec3>, peak: Vec3): Vec3 {
        val half = peak.length / 2
        val sum = rotations.fold(Vec3.ZERO) { acc, r ->
            if (r.length >= half && (r dot peak) > 0) acc + r else acc
        }
        return sum.normalized().takeIf { it.length > 0 } ?: peak.normalized()
    }

    /** Start and end times of each move past half the take's peak along its axis. */
    private fun bumps(samples: List<TimedHead>, along: List<Double>, peak: Double): List<Pair<Long, Long>> {
        val enter = peak * 0.5
        val exit = peak * 0.25
        val result = mutableListOf<Pair<Long, Long>>()
        var start = -1L
        along.forEachIndexed { index, degrees ->
            val time = samples[index].timeMs
            if (start < 0 && degrees >= enter) start = time
            else if (start >= 0 && degrees <= exit) {
                result += start to time
                start = -1L
            }
        }
        if (start >= 0) result += start to samples.last().timeMs
        return result
    }
}

/**
 * Drives one take: waits until the head has been still for [STILL_MS] (no countdowns), then captures
 * until the move is over and the head rests again, or [MAX_TAKE_MS] passes.
 */
class TakeRecorder {
    sealed interface Phase {
        /** [progress] 0..1 of the stillness gate. */
        data class Settling(val progress: Float) : Phase

        /** [degrees] is how far the head is from the start pose; [bumps] counts moves so far. */
        data class Capturing(val degrees: Double, val bumps: Int) : Phase

        data class Finished(val take: GestureTake) : Phase
    }

    var phase: Phase = Phase.Settling(0f)
        private set

    private var previous: TimedHead? = null
    private var lastMovingMs = -1L
    private val captured = mutableListOf<TimedHead>()
    private var startedMs = 0L
    private var peakDegrees = 0.0
    private var bumps = 0
    private var inBump = false
    private var maxTakeMs = MAX_TAKE_MS

    /** [timeScale] stretches the take's time limit with the user's move time. */
    fun reset(timeScale: Double = 1.0) {
        maxTakeMs = (MAX_TAKE_MS * timeScale).toLong()
        phase = Phase.Settling(0f)
        previous = null
        lastMovingMs = -1L
        captured.clear()
        peakDegrees = 0.0
        bumps = 0
        inBump = false
    }

    fun onSample(timeMs: Long, head: Quaternion) {
        val last = previous
        previous = TimedHead(timeMs, head)
        if (last != null) {
            val dt = (timeMs - last.timeMs).coerceAtLeast(1L)
            if (angleBetween(last.head, head).toDegrees() / (dt / 1000.0) > STILL_SPEED_DEGREES) lastMovingMs = timeMs
        } else {
            lastMovingMs = timeMs
        }
        when (phase) {
            is Phase.Settling -> tick(timeMs)
            is Phase.Capturing -> {
                captured += TimedHead(timeMs, head)
                val degrees = (captured.first().head.conjugate() * head).angle().toDegrees()
                peakDegrees = maxOf(peakDegrees, degrees)
                if (!inBump && degrees >= BUMP_ENTER_DEGREES) {
                    inBump = true
                    bumps++
                } else if (inBump && degrees <= BUMP_EXIT_DEGREES) {
                    inBump = false
                }
                phase = Phase.Capturing(degrees, bumps)
                tick(timeMs)
            }
            is Phase.Finished -> Unit
        }
    }

    fun tick(nowMs: Long) {
        when (phase) {
            is Phase.Settling -> {
                val anchor = previous ?: return
                val still = (nowMs - lastMovingMs).coerceAtLeast(0L)
                if (still >= STILL_MS) {
                    captured.clear()
                    captured += TimedHead(nowMs, anchor.head)
                    startedMs = nowMs
                    peakDegrees = 0.0
                    bumps = 0
                    inBump = false
                    phase = Phase.Capturing(0.0, 0)
                } else {
                    phase = Phase.Settling(still.toFloat() / STILL_MS)
                }
            }
            is Phase.Capturing -> {
                val moved = peakDegrees >= BUMP_ENTER_DEGREES
                val restedAfterMove = moved && nowMs - lastMovingMs >= REST_AFTER_MS
                if (restedAfterMove || nowMs - startedMs >= maxTakeMs) {
                    phase = Phase.Finished(GestureTake(captured.toList()))
                }
            }
            is Phase.Finished -> Unit
        }
    }

    companion object {
        const val STILL_MS = 700L
        const val REST_AFTER_MS = 600L
        const val MAX_TAKE_MS = 5_000L
        private const val STILL_SPEED_DEGREES = 15.0
        private const val BUMP_ENTER_DEGREES = 8.0
        private const val BUMP_EXIT_DEGREES = 4.0
    }
}
