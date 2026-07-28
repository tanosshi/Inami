package com.tanos.inami.designsystem.component

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class MiniPlayerBarTest {

    @Test
    fun `selection mode removes mini player corner radius`() {
        assertEquals(0.dp, miniPlayerTopCornerRadius(selectionActive = true))
    }

    @Test
    fun `leaving selection mode restores mini player corner radius`() {
        assertEquals(16.dp, miniPlayerTopCornerRadius(selectionActive = false))
    }
}
