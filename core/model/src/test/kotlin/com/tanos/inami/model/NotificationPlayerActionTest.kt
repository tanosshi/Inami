package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationPlayerActionTest {
    @Test
    fun `normalization preserves order and removes duplicates`() {
        assertEquals(
            listOf(NotificationPlayerAction.NEXT, NotificationPlayerAction.STOP),
            normalizeNotificationPlayerActions(
                listOf(
                    NotificationPlayerAction.NEXT,
                    NotificationPlayerAction.STOP,
                    NotificationPlayerAction.NEXT,
                ),
            ),
        )
    }

    @Test
    fun `normalization keeps autoplay control when list is empty`() {
        assertEquals(
            listOf(NotificationPlayerAction.AUTOPLAY),
            normalizeNotificationPlayerActions(emptyList()),
        )
    }

    @Test
    fun `normalization caps controls at four`() {
        assertEquals(
            NotificationPlayerAction.entries.take(4),
            normalizeNotificationPlayerActions(NotificationPlayerAction.entries),
        )
    }

    @Test
    fun `a new button lands where people expect it`() {
        val buttons = listOf(NotificationPlayerAction.PREVIOUS, NotificationPlayerAction.NEXT)
            .withNotificationAction(NotificationPlayerAction.SEEK_BACK)
            .withNotificationAction(NotificationPlayerAction.SEEK_FORWARD)
        assertEquals(
            listOf(
                NotificationPlayerAction.SEEK_BACK,
                NotificationPlayerAction.PREVIOUS,
                NotificationPlayerAction.NEXT,
                NotificationPlayerAction.SEEK_FORWARD,
            ),
            buttons,
        )
    }
}
