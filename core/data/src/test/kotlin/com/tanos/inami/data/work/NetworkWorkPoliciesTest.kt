package com.tanos.inami.data.work

import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkWorkPoliciesTest {

    @Test
    fun `only what a person asks for replaces the enrichment run in progress`() {
        assertEquals(ExistingWorkPolicy.REPLACE, NetworkWorkPolicies.enrichmentExistingWorkPolicy(automatic = false))
        assertEquals(ExistingWorkPolicy.KEEP, NetworkWorkPolicies.enrichmentExistingWorkPolicy(automatic = true))
    }

    @Test
    fun `network batches require connectivity and healthy battery`() {
        listOf(
            NetworkWorkPolicies.enrichmentConstraints(),
            NetworkWorkPolicies.translationConstraints(),
        ).forEach { constraints ->
            assertEquals(NetworkType.CONNECTED, constraints.requiredNetworkType)
            assertTrue(constraints.requiresBatteryNotLow())
        }
    }

    @Test
    fun `downloads require connectivity and available storage`() {
        val constraints = NetworkWorkPolicies.downloadConstraints()

        assertEquals(NetworkType.CONNECTED, constraints.requiredNetworkType)
        assertTrue(constraints.requiresStorageNotLow())
        assertFalse(constraints.requiresBatteryNotLow())
    }
}
