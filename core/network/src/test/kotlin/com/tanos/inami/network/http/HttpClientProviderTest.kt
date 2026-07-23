package com.tanos.inami.network.http

import org.junit.Assert.assertEquals
import org.junit.Test

class HttpClientProviderTest {
    @Test
    fun `shared client bounds the complete call`() {
        val client = HttpClientProvider.build()

        assertEquals(15_000, client.connectTimeoutMillis)
        assertEquals(30_000, client.readTimeoutMillis)
        assertEquals(30_000, client.writeTimeoutMillis)
        assertEquals(45_000, client.callTimeoutMillis)
    }
}
