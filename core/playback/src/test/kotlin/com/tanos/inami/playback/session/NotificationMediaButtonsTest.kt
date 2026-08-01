package com.tanos.inami.playback.session

import androidx.media3.session.CommandButton
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationMediaButtonsTest {
    @Test
    fun `four controls fill notification slots around transport`() {
        assertEquals(
            listOf(
                CommandButton.SLOT_BACK_SECONDARY,
                CommandButton.SLOT_BACK,
                CommandButton.SLOT_FORWARD,
                CommandButton.SLOT_FORWARD_SECONDARY,
            ),
            NotificationMediaButtons.slotsFor(4),
        )
    }

    @Test
    fun `three controls keep first action left of back`() {
        assertEquals(
            listOf(
                CommandButton.SLOT_BACK_SECONDARY,
                CommandButton.SLOT_BACK,
                CommandButton.SLOT_FORWARD,
            ),
            NotificationMediaButtons.slotsFor(3),
        )
    }

    @Test
    fun `shuffle display name reports configured mode and active state`() {
        assertEquals("Shuffle off", NotificationMediaButtons.shuffleDisplayName(false, false))
        assertEquals("Shuffle on", NotificationMediaButtons.shuffleDisplayName(false, true))
        assertEquals("Smart shuffle off", NotificationMediaButtons.shuffleDisplayName(true, false))
        assertEquals("Smart shuffle on", NotificationMediaButtons.shuffleDisplayName(true, true))
    }
}
