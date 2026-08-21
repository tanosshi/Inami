package com.tanos.inami.app

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DestinationShortcutTest {
    @Test
    fun `top row and numpad digits map to zero based destination indexes`() {
        assertEquals(0, destinationShortcutIndex(Key.One))
        assertEquals(4, destinationShortcutIndex(Key.Five))
        assertEquals(8, destinationShortcutIndex(Key.Nine))
        assertEquals(0, destinationShortcutIndex(Key.NumPad1))
        assertEquals(8, destinationShortcutIndex(Key.NumPad9))
    }

    @Test
    fun `non numeric keys do not select destinations`() {
        assertNull(destinationShortcutIndex(Key.F))
    }
}
