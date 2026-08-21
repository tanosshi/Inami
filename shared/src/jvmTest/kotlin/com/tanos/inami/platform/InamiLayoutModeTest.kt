package com.tanos.inami.platform

import org.junit.Assert.assertEquals
import org.junit.Test

class InamiLayoutModeTest {
    @Test
    fun compactRemainsAndroidSizedBelow600Dp() {
        assertEquals(InamiLayoutMode.Compact, inamiLayoutModeForWidth(320f))
        assertEquals(InamiLayoutMode.Compact, inamiLayoutModeForWidth(599.99f))
    }

    @Test
    fun mediumCoversResizableTabletAndNarrowDesktopWidths() {
        assertEquals(InamiLayoutMode.Medium, inamiLayoutModeForWidth(600f))
        assertEquals(InamiLayoutMode.Medium, inamiLayoutModeForWidth(999.99f))
    }

    @Test
    fun expandedStartsAt1000Dp() {
        assertEquals(InamiLayoutMode.Expanded, inamiLayoutModeForWidth(1_000f))
        assertEquals(InamiLayoutMode.Expanded, inamiLayoutModeForWidth(1_920f))
    }
}
