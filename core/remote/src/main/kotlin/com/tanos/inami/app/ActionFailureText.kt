package com.tanos.inami.app

import com.tanos.inami.remote.backend.RemoteBackendException
import com.tanos.inami.remote.ui.RemoteErrorMessages

fun actionFailureText(failure: Throwable?, fallback: String): String = when (failure) {
    is RemoteBackendException -> RemoteErrorMessages.forCode(failure.code, "")
    null -> fallback
    else -> failure.message?.takeIf(String::isNotBlank) ?: fallback
}
