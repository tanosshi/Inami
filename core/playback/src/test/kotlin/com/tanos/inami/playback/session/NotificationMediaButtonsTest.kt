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
}
