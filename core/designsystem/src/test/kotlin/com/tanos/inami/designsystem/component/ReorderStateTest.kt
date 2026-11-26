package com.tanos.inami.designsystem.component

import org.junit.Assert.*
import org.junit.Test

class ReorderStateTest {
    @Test fun aDragMovesByWholeRowsAndIsSentOnceWhenItEnds() {
        val state = ReorderState()
        state.start(index = 2, rowHeightPx = 100f)
        state.drag(80f, count = 10)
        state.drag(90f, count = 10)
        assertEquals(2, state.draggingIndex)
        assertEquals(2 to 4, state.finish(count = 10))
        assertNull(state.draggingIndex)
        assertEquals(0f, state.offsetPx, 0f)
    }

    @Test fun smallDragsAndCancelledDragsMoveNothingAndEndsAreClamped() {
        val state = ReorderState()
        state.start(3, 100f)
        state.drag(-40f, count = 10)
        assertNull(state.finish(10))

        state.start(1, 100f)
        state.drag(-500f, count = 10)
        assertEquals(1 to 0, state.finish(10))

        state.start(8, 100f)
        state.drag(700f, count = 10)
        assertEquals(8 to 9, state.finish(10))

        state.start(4, 100f)
        state.drag(300f, count = 10)
        state.cancel()
        assertNull(state.finish(10))
    }
}
