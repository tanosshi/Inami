package com.tanos.inami.feature.library.browse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSelectionControllerTest {

    @Test
    fun `toggle select all and clear keep selection consistent`() {
        val controller = TrackSelectionController()
        controller.syncAvailable(listOf(1, 2, 3))

        controller.toggle(2)
        assertEquals(setOf(2L), controller.selectedIds)
        assertTrue(controller.isActive)
        assertFalse(controller.allSelected)

        controller.selectAll()
        assertEquals(setOf(1L, 2L, 3L), controller.selectedIds)
        assertTrue(controller.allSelected)

        controller.clear()
        assertTrue(controller.selectedIds.isEmpty())
        assertFalse(controller.isActive)
    }

    @Test
    fun `select all before the song list is known keeps the selection`() {
        val controller = TrackSelectionController()
        controller.toggle(7)

        controller.selectAll()

        assertEquals(setOf(7L), controller.selectedIds)
        assertTrue(controller.isActive)
    }

    @Test
    fun `sync removes selections no longer present`() {
        val controller = TrackSelectionController()
        controller.syncAvailable(listOf(1, 2, 3))
        controller.selectAll()

        controller.syncAvailable(listOf(2, 4))

        assertEquals(setOf(2L), controller.selectedIds)
        assertEquals(listOf(2L, 4L), controller.availableIds)
    }
}
