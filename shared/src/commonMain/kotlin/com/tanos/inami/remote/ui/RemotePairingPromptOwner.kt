package com.tanos.inami.remote.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * A pairing request is shown in one place at a time (I12): on the Remote settings page while it is open, and
 * otherwise in the app-wide dialog, so the same request never appears twice.
 */
object RemotePairingPromptOwner {
    private val pages = MutableStateFlow(0)

    /** Whether a settings page is showing pairing requests itself. */
    val shownOnPage: StateFlow<Int> = pages.asStateFlow()

    /** A settings page takes over the requests while it is open; call the result when it closes. */
    fun claim(): () -> Unit {
        pages.update { it + 1 }
        var released = false
        return {
            if (!released) {
                released = true
                pages.update { (it - 1).coerceAtLeast(0) }
            }
        }
    }
}
