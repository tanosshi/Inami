package com.tanos.inami.feature.shell.shells

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TopNavigationScrollTargetTest {

    @Test
    fun `no overflow needs no scroll target`() {
        assertNull(
            topNavigationScrollTarget(
                tabIndex = 2,
                tabWidthPx = 100,
                tabsStartOffsetPx = 0,
                viewportWidthPx = 400,
                scrollValue = 0,
                maxScrollValue = 0,
            ),
        )
    }

    @Test
    fun `tab inside safe viewport stays still`() {
        assertNull(
            topNavigationScrollTarget(
                tabIndex = 2,
                tabWidthPx = 100,
                tabsStartOffsetPx = 0,
                viewportWidthPx = 500,
                scrollValue = 0,
                maxScrollValue = 600,
            ),
        )
    }

    @Test
    fun `right edge tab is centered`() {
        assertEquals(
            250,
            topNavigationScrollTarget(
                tabIndex = 4,
                tabWidthPx = 100,
                tabsStartOffsetPx = 0,
                viewportWidthPx = 400,
                scrollValue = 0,
                maxScrollValue = 700,
            ),
        )
    }

    @Test
    fun `left edge tab scrolls back within bounds`() {
        assertEquals(
            0,
            topNavigationScrollTarget(
                tabIndex = 1,
                tabWidthPx = 100,
                tabsStartOffsetPx = 0,
                viewportWidthPx = 400,
                scrollValue = 300,
                maxScrollValue = 700,
            ),
        )
    }

    @Test
    fun `last tab target clamps to maximum scroll`() {
        assertEquals(
            700,
            topNavigationScrollTarget(
                tabIndex = 10,
                tabWidthPx = 100,
                tabsStartOffsetPx = 0,
                viewportWidthPx = 400,
                scrollValue = 400,
                maxScrollValue = 700,
            ),
        )
    }
}
