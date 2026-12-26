package com.tanos.inami.playback.session

import androidx.media3.session.CommandButton
import com.tanos.inami.model.NotificationPlayerAction.AUTOPLAY
import com.tanos.inami.model.NotificationPlayerAction.NEXT
import com.tanos.inami.model.NotificationPlayerAction.PREVIOUS
import com.tanos.inami.model.NotificationPlayerAction.SHUFFLE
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
            NotificationMediaButtons.slotsFor(listOf(SHUFFLE, PREVIOUS, NEXT, AUTOPLAY)),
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
            NotificationMediaButtons.slotsFor(listOf(SHUFFLE, PREVIOUS, NEXT)),
        )
    }

    @Test
    fun `next stays right of play when the extra button comes last`() {
        assertEquals(
            listOf(
                CommandButton.SLOT_BACK,
                CommandButton.SLOT_FORWARD,
                CommandButton.SLOT_FORWARD_SECONDARY,
            ),
            NotificationMediaButtons.slotsFor(listOf(PREVIOUS, NEXT, AUTOPLAY)),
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
