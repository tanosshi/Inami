package com.tanos.inami.data.plugins

import com.tanos.inami.common.UserFacingException
import java.io.IOException
import java.net.UnknownHostException
import kotlinx.serialization.SerializationException

/** A server answered with something other than what was asked for. */
internal class UnexpectedAnswer(val status: Int) : IOException("Answered $status")

/**
 * Turns whatever went wrong into one plain sentence. The cause stays attached for the log; server names, codes and
 * error classes never end up in the sentence.
 */
internal object PluginProblems {
    enum class Asked(val notAnswering: String) {
        SOURCE_LIST("The source list isn't answering right now."),
        REPOSITORY("This repository isn't answering right now."),
        NEW_REPOSITORY("This repository isn't answering right now. Try again later."),
        PLUGIN_FILE("The server isn't answering right now. Try again later."),
    }

    const val OFFLINE = "You're offline."
    const val OFFLINE_MODE = "Inami is in offline mode."
    const val NO_LIST = "There's no plugin list at that address."
    const val NO_PLUGIN = "That link isn't a plugin file."
    const val NEEDS_UPDATE = "This needs a newer version of Inami."
    const val OWN_LIST_ONLY = "This version of Inami only uses its own list."
    const val CHANGED = "The file doesn't match the list, so Inami didn't add it. Refresh the list and try again."
    const val LINK_CHANGED = "The file behind this link has changed. Open the link again."
    const val OTHER_KIND = "This isn't the same kind of plugin any more. Uninstall the old one first."
    const val UNREADABLE = "Inami can't read this plugin."
    const val OTHER_SERVER = "This plugin uses a server it doesn't list, so Inami didn't add it."
    const val NOT_IN_THIS_VERSION = "This source isn't part of this version of Inami."

    fun explain(error: Throwable, asked: Asked, offlineMode: Boolean, connected: Boolean): UserFacingException = when {
        error is UserFacingException -> error
        offlineMode -> UserFacingException(OFFLINE_MODE, error)
        !connected -> UserFacingException(OFFLINE, error)
        asked == Asked.NEW_REPOSITORY && error.isWrongAddress() -> UserFacingException(NO_LIST, error)
        else -> UserFacingException(asked.notAnswering, error)
    }

    private fun Throwable.isWrongAddress(): Boolean =
        this is UnknownHostException || this is SerializationException || this is UnexpectedAnswer && status in 400..499
}
