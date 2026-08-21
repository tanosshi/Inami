package com.tanos.inami.app

import org.junit.Assert.assertEquals
import org.junit.Test

class MiniPlayerControlVisibilityTest {
    @Test
    fun `compact desktop player hides previous and repeat`() {
        assertEquals(
            MiniPlayerControlVisibility(showPrevious = false, showRepeat = false),
            miniPlayerControlVisibility(580f),
        )
    }

    @Test
    fun `medium desktop player reveals previous before repeat`() {
        assertEquals(
            MiniPlayerControlVisibility(showPrevious = true, showRepeat = false),
            miniPlayerControlVisibility(650f),
        )
    }

    @Test
    fun `wide desktop player exposes full transport`() {
        assertEquals(
            MiniPlayerControlVisibility(showPrevious = true, showRepeat = true),
            miniPlayerControlVisibility(740f),
        )
    }
}
