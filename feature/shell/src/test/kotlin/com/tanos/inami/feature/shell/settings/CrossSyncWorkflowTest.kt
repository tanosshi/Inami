package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.CrossSyncReport
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossSyncWorkflowTest {
    @Test
    fun `disabled and connection gates precede sync state`() {
        assertEquals(
            "disabled",
            crossSyncWorkflow(false, false, false, 0, CrossSyncUiState.Running).key,
        )
        assertEquals(
            "needs_connection",
            crossSyncWorkflow(true, false, true, 0, CrossSyncUiState.Idle).key,
        )
        assertEquals(
            "needs_connection",
            crossSyncWorkflow(true, true, false, 0, CrossSyncUiState.Idle).key,
        )
    }

    @Test
    fun `ready running complete and error states map to distinct heroes`() {
        assertEquals("ready", crossSyncWorkflow(true, true, true, 1, CrossSyncUiState.Idle).key)
        assertEquals("running", crossSyncWorkflow(true, true, true, 1, CrossSyncUiState.Running).key)
        assertEquals(
            "complete",
            crossSyncWorkflow(
                true,
                true,
                true,
                1,
                CrossSyncUiState.Complete(CrossSyncReport(1, 2, 0, 0)),
            ).key,
        )
        assertEquals(
            "error",
            crossSyncWorkflow(true, true, true, 1, CrossSyncUiState.Error("failed")).key,
        )
    }
}
