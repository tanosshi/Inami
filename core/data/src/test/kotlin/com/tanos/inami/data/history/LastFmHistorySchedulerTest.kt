package com.tanos.inami.data.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LastFmHistorySchedulerTest {

    @Test
    fun workAndJobIdentityIsStablePerCaseInsensitiveAccount() {
        assertEquals(
            LastFmHistoryScheduler.uniqueWorkName("Tanosshi"),
            LastFmHistoryScheduler.uniqueWorkName(" tanosshi "),
        )
        assertEquals(
            LastFmHistoryScheduler.jobId("Tanosshi"),
            LastFmHistoryScheduler.jobId(" tanosshi "),
        )
        assertNotEquals(
            LastFmHistoryScheduler.uniqueWorkName("tanosshi"),
            LastFmHistoryScheduler.uniqueWorkName("another"),
        )
    }
}
