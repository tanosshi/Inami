package com.tanos.inami.provider.youtube.network.invidious

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InvidiousInstancesTest {
    @Test
    fun `parses free text instance lists`() {
        assertEquals(
            listOf("https://yewtu.be", "https://inv.example.org", "http://192.168.1.20:3000"),
            parseInvidiousInstances(
                "yewtu.be, https://inv.example.org/\nhttp://192.168.1.20:3000 ; yewtu.be",
            ),
        )
    }

    @Test
    fun `blank text means no configured instances`() {
        assertTrue(parseInvidiousInstances(" \n ,").isEmpty())
    }
}
