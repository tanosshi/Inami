package com.tanos.inami.designsystem.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TopNavigationScrollTargetTest {
    @Test
    fun noOverflowNeedsNoScrollTarget() {
        assertNull(topNavigationScrollTarget(2, 100, 0, 400, 0, 0))
    }

    @Test
    fun tabInsideSafeViewportStaysStill() {
        assertNull(topNavigationScrollTarget(2, 100, 0, 500, 0, 600))
    }

    @Test
    fun rightEdgeTabIsCentered() {
        assertEquals(250, topNavigationScrollTarget(4, 100, 0, 400, 0, 700))
    }

    @Test
    fun leftEdgeTabScrollsBackWithinBounds() {
        assertEquals(0, topNavigationScrollTarget(1, 100, 0, 400, 300, 700))
    }

    @Test
    fun lastTabTargetClampsToMaximumScroll() {
        assertEquals(700, topNavigationScrollTarget(10, 100, 0, 400, 400, 700))
    }
}
