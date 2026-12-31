package com.tanos.inami.model

enum class LastFmKeyProblem {
    MISSING,
    INVALID,
    SUSPENDED,
    BAD_SECRET,
}

/** The key Inami works with, and one more that was put next to it. */
enum class LastFmKeySlot { MAIN, ADDED }

/** What a newly entered key does to the ones that are already there. */
enum class LastFmKeyPlacement { ADD, REPLACE }

data class LastFmAccessState(
    /** The main key is the person's own instead of the one that comes with Inami. */
    val usingOwnKey: Boolean = false,
    val ownKeyHint: String? = null,
    /** The last characters of the added key, or null without one. */
    val addedKeyHint: String? = null,
    val addedKeyProblem: LastFmKeyProblem? = null,
    /** The added key came without its shared secret, so it can read but never sign in. */
    val addedKeyReadsOnly: Boolean = false,
    /** The key that signs in, sends plays and loves songs. A Last.fm sign-in belongs to the key it was made with. */
    val signInKey: LastFmKeySlot = LastFmKeySlot.MAIN,
    /** The key that loads stats, tags and similar songs. */
    val readKey: LastFmKeySlot = LastFmKeySlot.MAIN,
    /** "Adapt Inami to me" is on. Without it an added key stays unused. */
    val adapting: Boolean = true,
    /** About the key that signs in. */
    val keyProblem: LastFmKeyProblem? = null,
    /** No key in use may read anything, because their owners have no Last.fm Pro. */
    val scrobblesOnly: Boolean = false,
    /** The key that signs in may not love songs, even when another one reads. */
    val lovesRefused: Boolean = false,
    val pausedUntilMs: Long = 0L,
    val longPause: Boolean = false,
    val recentFailures: Int = 0,
    val failureLimit: Int = 5,
) {
    val hasAddedKey: Boolean get() = addedKeyHint != null
    val hasOwnKey: Boolean get() = usingOwnKey || hasAddedKey

    fun isPaused(nowMs: Long): Boolean = pausedUntilMs > nowMs
}

sealed interface LastFmKeyCheck {
    /** Last.fm accepts the key. [scrobblesOnly] is null when it didn't say whether the key may read anything. */
    data class Saved(val scrobblesOnly: Boolean? = null) : LastFmKeyCheck
    data object InvalidKey : LastFmKeyCheck
    data object BadSecret : LastFmKeyCheck
    /** Entered without its secret, and Last.fm lets it read nothing either. */
    data object NeedsSecret : LastFmKeyCheck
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
        is LastFmKeyCheck.Saved, LastFmKeyCheck.NeedsSecret, LastFmKeyCheck.Unreachable -> false
    }

private const val HTTP_FORBIDDEN = 403

/** Session refused, service offline and trial expired: the request holds nothing but the key they could be about. */
private val KEY_REFUSED_CODES = setOf(9, 11, 28)
