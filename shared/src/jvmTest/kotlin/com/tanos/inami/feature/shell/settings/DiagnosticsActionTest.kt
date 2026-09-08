package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticsActionTest {

    @Test
    fun `diagnostics split menu keeps view logs then debug`() {
        assertEquals(
            listOf("View logs", "Debug"),
            DiagnosticsAction.entries.map { it.label },
        )
    }
}
