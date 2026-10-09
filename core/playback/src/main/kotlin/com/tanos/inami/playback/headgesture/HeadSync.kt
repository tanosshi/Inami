package com.tanos.inami.playback.headgesture

/**
 * "Look straight ahead… now nod once." Waits for a still pose, captures the first nod excursion and
 * derives `budToHead`. Runs on the clock through [tick] because samples slow to ~1/s when still.
 */
class HeadSync {

    sealed interface Phase {
        /** [progress] fills 0..1 while the head stays still. */
        data class Settling(val progress: Float) : Phase
        data class WaitingForNod(val degrees: Float) : Phase
        data class Done(val budToHead: Quaternion, val headingRadians: Double) : Phase
    }

    enum class Rejection { NOT_A_NOD, HELD_TOO_LONG, TOO_SMALL }

    var phase: Phase = Phase.Settling(0f)
        private set

    /** Why the last nod attempt didn't count; cleared when the next one starts. */
    var rejection: Rejection? = null
        private set

    private var previous: Quaternion? = null
    private var previousTimeMs = 0L
    private var neutral: Quaternion? = null
    private var stillSinceMs = -1L
    private var excursionStartMs = -1L
    private var peak: Quaternion? = null
    private var peakDegrees = 0.0

    fun reset() {
        phase = Phase.Settling(0f)
        rejection = null
        previous = null
        neutral = null
        stillSinceMs = -1L
        excursionStartMs = -1L
        peak = null
        peakDegrees = 0.0
    }

    fun onSample(timeMs: Long, orientation: Quaternion) {
        val last = previous
        val speed = if (last == null) 0.0 else {
            angleBetween(last, orientation).toDegrees() / ((timeMs - previousTimeMs).coerceAtLeast(1L) / 1000.0)
        }
        previous = orientation
        previousTimeMs = timeMs
        when (phase) {
            is Phase.Settling -> settle(timeMs, orientation, speed)
            is Phase.WaitingForNod -> watchNod(timeMs, orientation, speed)
            is Phase.Done -> Unit
        }
    }

    fun tick(nowMs: Long) {
        if (phase is Phase.Settling && stillSinceMs >= 0) {
            val progress = ((nowMs - stillSinceMs).toFloat() / STILL_MS).coerceIn(0f, 1f)
            if (progress >= 1f && neutral != null) {
                phase = Phase.WaitingForNod(0f)
            } else {
                phase = Phase.Settling(progress)
            }
        }
        if (phase is Phase.WaitingForNod && excursionStartMs >= 0 && nowMs - excursionStartMs > MAX_EXCURSION_MS) {
            reject(Rejection.HELD_TOO_LONG)
        }
    }

    private fun settle(timeMs: Long, orientation: Quaternion, speed: Double) {
        if (speed > REST_SPEED) {
            stillSinceMs = -1L
            phase = Phase.Settling(0f)
            return
        }
        neutral = orientation
        if (stillSinceMs < 0) stillSinceMs = timeMs
        tick(timeMs)
    }

    private fun watchNod(timeMs: Long, orientation: Quaternion, speed: Double) {
        val base = neutral ?: return
        val degrees = angleBetween(base, orientation).toDegrees()
        phase = Phase.WaitingForNod(degrees.toFloat())
        if (excursionStartMs < 0) {
            if (degrees >= START_DEGREES) {
                excursionStartMs = timeMs
                rejection = null
                peak = orientation
                peakDegrees = degrees
            } else if (speed < REST_SPEED) {
                neutral = orientation
            }
            return
        }
        if (degrees > peakDegrees) {
            peak = orientation
            peakDegrees = degrees
        }
        if (timeMs - excursionStartMs > MAX_EXCURSION_MS) {
            reject(Rejection.HELD_TOO_LONG)
            return
        }
        if (degrees <= BACK_DEGREES || degrees < peakDegrees * 0.4) {
            val top = peak ?: return
            if (peakDegrees < MIN_PEAK_DEGREES) return reject(Rejection.TOO_SMALL)
            val budToHead = HeadFrame.syncFromNod(base, top) ?: return reject(Rejection.NOT_A_NOD)
            val heading = HeadFrame.heading(HeadFrame.headOrientation(base, budToHead))
            phase = Phase.Done(budToHead, heading)
        }
    }

    private fun reject(reason: Rejection) {
        rejection = reason
        excursionStartMs = -1L
        peak = null
        peakDegrees = 0.0
        stillSinceMs = -1L
        neutral = null
        phase = Phase.Settling(0f)
    }

    private companion object {
        const val STILL_MS = 700L
        const val REST_SPEED = 25.0
        const val START_DEGREES = 8.0
        const val MIN_PEAK_DEGREES = 12.0
        const val BACK_DEGREES = 6.0
        const val MAX_EXCURSION_MS = 1_500L
    }
}
