package com.tanos.inami.model

enum class LastFmKeyProblem {
    MISSING,
    INVALID,
    SUSPENDED,
    BAD_SECRET,
}

data class LastFmAccessState(
    val usingOwnKey: Boolean = false,
    val ownKeyHint: String? = null,
    val keyProblem: LastFmKeyProblem? = null,
    val pausedUntilMs: Long = 0L,
    val longPause: Boolean = false,
    val recentFailures: Int = 0,
    val failureLimit: Int = 5,
) {
    fun isPaused(nowMs: Long): Boolean = pausedUntilMs > nowMs
}

sealed interface LastFmKeyCheck {
    data object Saved : LastFmKeyCheck
    data object InvalidKey : LastFmKeyCheck
    data object BadSecret : LastFmKeyCheck
    data object Suspended : LastFmKeyCheck
    data object Unreachable : LastFmKeyCheck
    data class Failed(val message: String) : LastFmKeyCheck
}
