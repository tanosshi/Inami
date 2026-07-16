package com.tanos.inami.feature.streaming.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadsWorkflowTest {
    @Test
    fun `active work owns the hero state`() {
        val workflow = downloadsWorkflow(
            totalCount = 3,
            activeCount = 2,
            completedCount = 1,
            failedCount = 0,
            activityStatus = "Downloading",
        )

        assertEquals("running", workflow.key)
        assertEquals("Downloading 2 items", workflow.title)
    }

    @Test
    fun `failure takes precedence over completed work`() {
        val workflow = downloadsWorkflow(
            totalCount = 2,
            activeCount = 0,
            completedCount = 1,
            failedCount = 1,
            activityStatus = null,
        )

        assertEquals("attention", workflow.key)
    }

    @Test
    fun `completed queue uses complete hero`() {
        val workflow = downloadsWorkflow(
            totalCount = 1,
            activeCount = 0,
            completedCount = 1,
            failedCount = 0,
            activityStatus = null,
        )

        assertEquals("complete", workflow.key)
    }
}
