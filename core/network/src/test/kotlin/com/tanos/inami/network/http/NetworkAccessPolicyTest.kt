package com.tanos.inami.network.http

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkAccessPolicyTest {

    @Test
    fun `offline policy rejects network access and can be re-enabled`() {
        val policy = NetworkAccessPolicy()

        assertFalse(policy.isOffline)
        policy.setOffline(true)
        assertTrue(policy.isOffline)

        val error = runCatching { policy.requireOnline() }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(NetworkAccessPolicy.OFFLINE_MESSAGE, error?.message)

        policy.setOffline(false)
        policy.requireOnline()
    }
}
