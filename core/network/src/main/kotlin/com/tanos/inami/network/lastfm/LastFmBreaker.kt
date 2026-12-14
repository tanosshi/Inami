package com.tanos.inami.network.lastfm

data class LastFmBreakerSnapshot(
    val failures: List<Long> = emptyList(),
    val step: Int = 0,
    val pausedUntilMs: Long = 0L,
    val longPause: Boolean = false,
) {
    val failureLimit: Int get() = if (step == 0) FIRST_LIMIT else SECOND_LIMIT

    fun isPaused(nowMs: Long): Boolean = pausedUntilMs > nowMs

    fun settled(nowMs: Long): LastFmBreakerSnapshot {
        val recent = failures.filter { nowMs - it in 0 until WINDOW_MS }
        val calm = step > 0 && !isPaused(nowMs) && nowMs - pausedUntilMs >= STEP_DECAY_MS
        return if (calm) {
            LastFmBreakerSnapshot(failures = recent)
        } else if (recent.size != failures.size) {
            copy(failures = recent)
        } else {
            this
        }
    }

    fun withFailure(nowMs: Long): LastFmBreakerSnapshot {
        val current = settled(nowMs)
        if (current.isPaused(nowMs)) return current
        val failures = current.failures + nowMs
        if (failures.size < current.failureLimit) return current.copy(failures = failures)
        val first = current.step == 0
        return LastFmBreakerSnapshot(
            failures = emptyList(),
            step = 1,
            pausedUntilMs = nowMs + if (first) FIRST_PAUSE_MS else SECOND_PAUSE_MS,
            longPause = !first,
        )
    }

    fun resumed(): LastFmBreakerSnapshot = copy(failures = emptyList(), pausedUntilMs = 0L, longPause = false)

    companion object {
        const val FIRST_LIMIT = 5
        const val SECOND_LIMIT = 10
        const val WINDOW_MS = 60L * 60L * 1_000L
        const val FIRST_PAUSE_MS = 4L * WINDOW_MS
        const val SECOND_PAUSE_MS = 24L * WINDOW_MS
        const val STEP_DECAY_MS = 24L * WINDOW_MS
    }
}
