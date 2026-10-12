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

open class UserFacingException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

val Throwable.userMessage: String?
    get() {
        causeChain().firstOrNull { it is UserFacingException }?.message?.let { return it }
        return when (causeChain().last()) {
            is UnknownHostException,
            is ConnectException,
            is NoRouteToHostException,
            -> OFFLINE_MESSAGE

            is SocketTimeoutException -> TIMEOUT_MESSAGE
            is SecurityException -> PERMISSION_MESSAGE
            is FileNotFoundException -> MISSING_FILE_MESSAGE
            else -> null
        }
    }

fun Throwable.toUserMessage(fallback: String): String = userMessage ?: fallback

fun Throwable.causeChain(): Sequence<Throwable> = sequence {
    val visited = HashSet<Throwable>()
    var current: Throwable? = this@causeChain
    while (current != null && visited.add(current)) {
        yield(current)
        current = current.cause
    }
}
