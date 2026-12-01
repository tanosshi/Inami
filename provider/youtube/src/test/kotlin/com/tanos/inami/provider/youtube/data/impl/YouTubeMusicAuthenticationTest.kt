package com.tanos.inami.provider.youtube.data.impl

import java.io.IOException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeMusicAuthenticationTest {
    @Test
    fun `recognizes authentication status through cause chain`() {
        val failure = IOException(
            "Request failed",
            IllegalStateException("YouTube Music returned HTTP 403"),
        )

        assertTrue(isYouTubeMusicAuthenticationFailure(failure))
    }

    @Test
    fun `does not treat transient transport failure as authentication`() {
        assertFalse(
            isYouTubeMusicAuthenticationFailure(
                IOException("Connection timed out"),
            ),
        )
    }
}
