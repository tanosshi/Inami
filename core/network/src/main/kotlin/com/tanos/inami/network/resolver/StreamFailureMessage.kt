package com.tanos.inami.network.resolver

import com.tanos.inami.common.causeChain
import com.tanos.inami.common.userMessage
import com.tanos.inami.model.ResolveError
import com.tanos.inami.network.http.NetworkAccessPolicy
import java.io.IOException

private const val OFFLINE_MODE_MESSAGE = "Inami is in offline mode. Turn it off to go online."
private const val CONNECTION_MESSAGE = "Couldn't reach the service. Check your connection and try again."
private const val NO_AUDIO_MESSAGE = "No playable audio was found for this track."
private const val ENGINES_EXHAUSTED_MESSAGE = "No streaming engine could open this track. Try another version."
private const val STREAM_FALLBACK_MESSAGE =
    "The service didn't return a playable stream. Try again, or pick other sources to try in Settings › Accounts & sources › If a song won't play."
private const val BOT_CHECK_MESSAGE =
    "YouTube asked for a sign-in check. Try again, or turn on Alternate YouTube client in Settings › Accounts & sources › If a song won't play › Advanced."
private const val SABR_MESSAGE =
    "YouTube offered only its newer stream type, which Inami can't play yet. Try another version."
private const val DRM_MESSAGE = "This SoundCloud track is DRM protected and cannot be played."
private const val GO_PLUS_MESSAGE = "This SoundCloud track needs Go+ and can't be played here."
private const val REGION_MESSAGE = "This track is not available in your country."
private const val RATE_LIMIT_MESSAGE = "SoundCloud is limiting requests. Wait a minute and try again."

private val BOT_CHECK_MARKERS = listOf("not a bot", "sign in to confirm", "po token", "botguard")
private val SABR_MARKERS = listOf("sabr-only", "sabr only")
private val DRM_MARKERS = listOf("drm protected", "drm-protected", "cbc-encrypted", "ctr-encrypted")
private val GO_PLUS_MARKERS = listOf("go+ track", "soundcloud go+")
private val REGION_MARKERS = listOf("not available in your country", "geographic", "geo-blocked")
private val RATE_LIMIT_MARKERS = listOf("http 429", "rate limit", "too many requests")

fun Throwable.onlineFailureMessage(fallback: String): String = when {
    causeChain().any { it.message == NetworkAccessPolicy.OFFLINE_MESSAGE } -> OFFLINE_MODE_MESSAGE
    else -> userMessage ?: if (causeChain().any { it is IOException }) CONNECTION_MESSAGE else fallback
}

fun Throwable.streamFailureMessage(): String {
    val fallback = when (val error = causeChain().firstNotNullOfOrNull { (it as? ResolveException)?.error }) {
        ResolveError.Network -> CONNECTION_MESSAGE
        ResolveError.NoAudioStream -> NO_AUDIO_MESSAGE
        ResolveError.AllBackendsExhausted -> ENGINES_EXHAUSTED_MESSAGE
        ResolveError.UnsupportedProtectedStream -> error.toString()
        is ResolveError.ExtractorFailed, null -> STREAM_FALLBACK_MESSAGE
    }
    // The service's own wording is the only clue to why it refused; name the cause instead of a generic retry.
    val text = causeChain().joinToString(" | ") { it.message.orEmpty() }.lowercase()
    val specific = when {
        BOT_CHECK_MARKERS.any(text::contains) -> BOT_CHECK_MESSAGE
        SABR_MARKERS.any(text::contains) -> SABR_MESSAGE
        GO_PLUS_MARKERS.any(text::contains) -> GO_PLUS_MESSAGE
        DRM_MARKERS.any(text::contains) -> DRM_MESSAGE
        RATE_LIMIT_MARKERS.any(text::contains) -> RATE_LIMIT_MESSAGE
        REGION_MARKERS.any(text::contains) -> REGION_MESSAGE
        else -> null
    }
    return onlineFailureMessage(specific ?: fallback)
}
