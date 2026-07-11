package com.tanos.inami.playback.session

import androidx.media3.session.CommandButton
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationMediaButtonsTest {
    @Test
    fun `five controls fill notification slots from left to right`() {
        assertEquals(
            listOf(
                CommandButton.SLOT_BACK_SECONDARY,
                CommandButton.SLOT_BACK,
                CommandButton.SLOT_CENTRAL,
                CommandButton.SLOT_FORWARD,
                CommandButton.SLOT_FORWARD_SECONDARY,
            ),
            NotificationMediaButtons.slotsFor(5),
        )
    }

    @Test
    fun `three controls use back central and forward slots`() {
        assertEquals(
            listOf(CommandButton.SLOT_BACK, CommandButton.SLOT_CENTRAL, CommandButton.SLOT_FORWARD),
            NotificationMediaButtons.slotsFor(3),
        )
    }
}
