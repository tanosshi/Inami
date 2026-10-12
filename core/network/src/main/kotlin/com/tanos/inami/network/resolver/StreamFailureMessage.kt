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
    "The service didn't return a playable stream. Try again, or switch the streaming engine in Providers."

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
    return onlineFailureMessage(fallback)
}
