package com.tanos.inami.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class ResultTest {
    @Test
    fun `asResult rethrows cancellation`() = runTest {
        try {
            flow<Int> { throw CancellationException("cancel") }.asResult().toList()
            fail("CancellationException was swallowed")
        } catch (error: CancellationException) {
            assertEquals("cancel", error.message)
        }
    }
}
