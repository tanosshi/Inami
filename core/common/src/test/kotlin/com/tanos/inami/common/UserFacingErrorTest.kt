package com.tanos.inami.common

import java.io.FileNotFoundException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Test

class UserFacingErrorTest {

    @Test
    fun `network failures use actionable messages`() {
        assertEquals(
            "You're offline. Check your connection and try again.",
            UnknownHostException().toUserMessage("fallback"),
        )
        assertEquals(
            "The request timed out. Try again.",
            SocketTimeoutException().toUserMessage("fallback"),
        )
    }

    @Test
    fun `permission and missing file failures use actionable messages`() {
        assertEquals(
            "Permission denied. Check the app's permissions and try again.",
            SecurityException().toUserMessage("fallback"),
        )
        assertEquals(
            "The selected file is no longer available.",
            FileNotFoundException().toUserMessage("fallback"),
        )
    }

    @Test
    fun `unknown and wrapped failures use safe fallbacks`() {
        assertEquals("Could not finish", IllegalStateException("database internals").toUserMessage("Could not finish"))
        assertEquals(
            "You're offline. Check your connection and try again.",
            IllegalStateException(UnknownHostException()).toUserMessage("fallback"),
        )
    }
}
