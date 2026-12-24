package com.tanos.inami.common

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderResultTest {
    @Test
    fun `http failures keep authentication rate limit and empty distinct`() {
        val authentication = ProviderFailureMapper.fromHttpStatus("Last.fm", "profile", 401)
        val limited = ProviderFailureMapper.fromHttpStatus(
            provider = "Last.fm",
            operation = "tags",
            statusCode = 429,
            retryAfterMillis = 12_000L,
        )
        val empty = ProviderFailureMapper.fromHttpStatus("LRCLIB", "lyrics", 404)

        assertEquals(
            ProviderFailureType.AUTHENTICATION_REQUIRED,
            (authentication as ProviderResult.Failure).details.type,
        )
        assertFalse(authentication.details.retrySafe)
        assertEquals(ProviderUserAction.RECONNECT, authentication.details.userAction)
        assertEquals(ProviderFailureType.RATE_LIMITED, (limited as ProviderResult.Failure).details.type)
        assertEquals(12_000L, limited.details.retryAfterMillis)
        assertTrue(limited.details.retrySafe)
        assertTrue(empty is ProviderResult.Empty)
    }

    @Test
    fun `throwable failures keep offline timeout and cancellation distinct`() {
        val offline = ProviderFailureMapper.fromThrowable("provider", "fetch", UnknownHostException())
        val timeout = ProviderFailureMapper.fromThrowable("provider", "fetch", SocketTimeoutException())
        val cancelled = ProviderFailureMapper.fromThrowable("provider", "fetch", CancellationException())

        assertEquals(ProviderFailureType.OFFLINE, (offline as ProviderResult.Failure).details.type)
        assertEquals(ProviderFailureType.TIMEOUT, (timeout as ProviderResult.Failure).details.type)
        assertTrue(cancelled is ProviderResult.Cancelled)
    }

    @Test
    fun `diagnostics redact secrets and private url details`() {
        val redacted = ProviderDiagnostics.redact(
            "Authorization: Bearer abc.def Cookie=session=secret\n" +
                "password=hunter2 https://media.example/private/song?id=42&token=abc",
        )

        assertFalse(redacted.contains("abc.def"))
        assertFalse(redacted.contains("hunter2"))
        assertFalse(redacted.contains("/private/song"))
        assertFalse(redacted.contains("id=42"))
        assertTrue(redacted, redacted.contains("https://media.example/…"))
    }

    @Test
    fun `secrets go in every form a log line writes them`() {
        listOf(
            "refresh failed, access_token=leaked1 expires in 5",
            """{"refresh_token":"leaked1","ok":true}""",
            """{"api_key": "leaked1"}""",
            "Cookie: SID=other; HSID=leaked1; path=/",
            "Authorization: Basic leaked1",
            "header client-secret : leaked1",
        ).forEach { line ->
            val redacted = ProviderDiagnostics.redact(line)
            assertFalse(redacted, "leaked1" in redacted)
        }
        assertEquals("5 tokens left, 3 songs", ProviderDiagnostics.redact("5 tokens left, 3 songs"))
    }
}
