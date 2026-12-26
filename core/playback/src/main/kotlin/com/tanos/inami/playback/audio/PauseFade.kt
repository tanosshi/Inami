package com.tanos.inami.playback.audio

import android.os.SystemClock

/**
 * Softens pausing and resuming. The app side [request]s a fade right before it pauses or plays, so everything that
 * must be silent at once, such as unplugged headphones or a call, never fades. The sink then plays it out.
 */
internal class PauseFade(private val now: () -> Long = SystemClock::elapsedRealtime) {
    @Volatile var enabled = false

    @Volatile private var requestedAtMs = NEVER

    fun request() {
        if (enabled) requestedAtMs = now()
    }

    fun cancelRequest() {
        requestedAtMs = NEVER
    }

    /** A request that led to nothing, like pausing twice, must not soften whatever pauses the music later. */
    fun take(): Boolean {
        val requestedAt = requestedAtMs
        requestedAtMs = NEVER
        return requestedAt != NEVER && now() - requestedAt <= REQUEST_LIFETIME_MS
    }

    private companion object {
        const val NEVER = Long.MIN_VALUE
        const val REQUEST_LIFETIME_MS = 500L
    }
}

/** Moves a volume in small steps on the thread it is used on. [schedule] runs a step after a delay. */
internal class VolumeRamp(
    private val schedule: (Runnable, Long) -> Unit,
    private val unschedule: (Runnable) -> Unit,
    private val apply: (Float) -> Unit,
) {
    private var level = 1f
    private var target = 1f
    private var onDone: (() -> Unit)? = null
    private val step = Runnable(::advance)

    /** What the ear hears as an even fade: the volume follows the square of the level. */
    val factor: Float get() = level * level

    fun jumpTo(value: Float) {
        level = value
        apply(factor)
    }

    fun rampTo(value: Float, done: () -> Unit = {}) {
        unschedule(step)
        target = value
        onDone = done
        advance()
    }

    /** Ends a running ramp at once, as if it had finished. */
    fun finish() {
        val done = onDone ?: return
        unschedule(step)
        onDone = null
        level = target
        done()
    }

    /** Forgets a running ramp without finishing it. */
    fun stop() {
        unschedule(step)
        onDone = null
    }

    private fun advance() {
        val change = STEP_MS / DURATION_MS
        level = if (target > level) minOf(target, level + change) else maxOf(target, level - change)
        apply(factor)
        if (level != target) {
            schedule(step, STEP_MS.toLong())
        } else {
            val done = onDone
            onDone = null
            done?.invoke()
        }
    }

    private companion object {
        const val STEP_MS = 10f
        const val DURATION_MS = 250f
    }
}
