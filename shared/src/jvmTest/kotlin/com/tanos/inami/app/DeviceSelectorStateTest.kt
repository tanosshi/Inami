package com.tanos.inami.app

import org.junit.Assert.*
import org.junit.Test

class DeviceSelectorStateTest {
    @Test fun aFailedActionIsShownOnlyUntilTheSelectorIsClosedOrReopened() {
        val selector = DeviceSelectorState()
        selector.open()
        selector.actionFinished("Couldn't switch back to this device. Try again")
        assertTrue(selector.isOpen)
        assertEquals("Couldn't switch back to this device. Try again", selector.error)

        selector.dismiss()
        assertFalse(selector.isOpen)
        assertNull(selector.error)

        selector.actionFinished("Stale failure from an earlier visit")
        selector.open()
        assertNull(selector.error)

        selector.actionFinished(null)
        assertFalse(selector.isOpen)
        assertNull(selector.error)
    }
}
