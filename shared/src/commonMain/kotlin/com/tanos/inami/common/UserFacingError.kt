package com.tanos.inami.common

import java.io.FileNotFoundException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

private const val OFFLINE_MESSAGE = "You're offline. Check your connection and try again."
private const val TIMEOUT_MESSAGE = "The request timed out. Try again."
private const val PERMISSION_MESSAGE = "Permission denied. Check the app's permissions and try again."
private const val MISSING_FILE_MESSAGE = "The selected file is no longer available."

val Throwable.userMessage: String?
    get() = when (rootCause()) {
        is UnknownHostException,
        is ConnectException,
        is NoRouteToHostException,
        -> OFFLINE_MESSAGE

        is SocketTimeoutException -> TIMEOUT_MESSAGE
        is SecurityException -> PERMISSION_MESSAGE
        is FileNotFoundException -> MISSING_FILE_MESSAGE
        else -> null
    }

fun Throwable.toUserMessage(fallback: String): String = userMessage ?: fallback

private fun Throwable.rootCause(): Throwable {
    var current = this
    val visited = mutableSetOf<Throwable>()
    while (current.cause != null && visited.add(current)) {
        current = current.cause!!
    }
    return current
}
