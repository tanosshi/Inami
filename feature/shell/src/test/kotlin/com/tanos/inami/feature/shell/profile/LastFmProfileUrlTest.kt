package com.tanos.inami.feature.shell.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LastFmProfileUrlTest {
    @Test
    fun `blank username has no Last fm profile url`() {
        assertNull(lastFmProfileUrl(""))
        assertNull(lastFmProfileUrl("   "))
    }

    @Test
    fun `username is encoded as one Last fm path segment`() {
        assertEquals(
            "https://www.last.fm/user/listener%20name%2Falt",
            lastFmProfileUrl("  listener name/alt  "),
        )
    }
}
