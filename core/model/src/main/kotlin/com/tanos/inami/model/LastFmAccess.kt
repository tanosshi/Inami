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
    data class Failed(val message: String, val apiCode: Int? = null, val httpCode: Int? = null) : LastFmKeyCheck
}

/**
 * Last.fm answered that it doesn't work with this key, so signing in can't either. No answer, a busy server or an
 * error about something else says nothing about the key.
 */
val LastFmKeyCheck.refusesKey: Boolean
    get() = when (this) {
        LastFmKeyCheck.InvalidKey, LastFmKeyCheck.BadSecret, LastFmKeyCheck.Suspended -> true
        is LastFmKeyCheck.Failed -> httpCode == HTTP_FORBIDDEN || apiCode in KEY_REFUSED_CODES
        LastFmKeyCheck.Saved, LastFmKeyCheck.Unreachable -> false
    }

private const val HTTP_FORBIDDEN = 403

/** Session refused, service offline and trial expired: the request holds nothing but the key they could be about. */
private val KEY_REFUSED_CODES = setOf(9, 11, 28)
