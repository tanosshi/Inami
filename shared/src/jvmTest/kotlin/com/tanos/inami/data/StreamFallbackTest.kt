package com.tanos.inami.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StreamFallbackTest {
    @Test fun primarySuccessSkipsFallback() = runBlocking {
        assertEquals("audio", resolveWithFallback({ "audio" }, { error("unneeded") }, { error("unneeded") }))
    }
    @Test fun extractionFailureUsesFallback() = runBlocking {
        assertEquals("fallback", resolveWithFallback({ error("no audio streams") }, { true }, { "fallback" }))
    }
    @Test fun cancellationNeverStartsFallback() = runBlocking {
        try {
            resolveWithFallback({ throw CancellationException("superseded") }, { error("must not run") }, { error("must not run") })
            fail("Expected cancellation")
        } catch (expected: CancellationException) {
            assertEquals("superseded", expected.message)
        }
    }
    @Test fun unavailableEngineAndNestedFailuresAreActionable() = runBlocking {
        val error = runCatching {
            resolveWithFallback({ throw IllegalStateException("extraction", IllegalArgumentException("restricted stream")) },
                { false }, { "audio" })
        }.exceptionOrNull()!!
        assertTrue(error.message.orEmpty().contains("restricted stream"))
        assertTrue(error.message.orEmpty().contains("Settings"))
        val both = runCatching {
            resolveWithFallback({ error("NewPipe failure") }, { true }, { error("unavailable content") })
        }.exceptionOrNull()!!
        assertTrue(both.message.orEmpty().contains("NewPipe failure"))
        assertTrue(both.message.orEmpty().contains("unavailable content"))
    }
}
