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
    fun `normalization keeps automatic control when list is empty`() {
        assertEquals(
            listOf(NotificationPlayerAction.AUTO),
            normalizeNotificationPlayerActions(emptyList()),
        )
    }
}
