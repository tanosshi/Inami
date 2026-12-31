package com.tanos.inami.data.impl

import android.content.IntentSender
import com.tanos.inami.data.DeviceDeleteResult
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.RecyclingBinRepository.SystemDeleteOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceDeleteRequestsImplTest {

    private val sender = mockk<IntentSender>()
    private val bin = mockk<RecyclingBinRepository>(relaxed = true)

    private fun TestScope.requests() = DeviceDeleteRequestsImpl(bin, backgroundScope)

    private fun TestScope.results(requests: DeviceDeleteRequestsImpl): MutableList<DeviceDeleteResult> {
        val results = mutableListOf<DeviceDeleteResult>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { requests.results.toList(results) }
        return results
    }

    @Test
    fun `files deleted without consent report at once`() = runTest {
        coEvery { bin.deleteFromDevice(listOf(1L, 2L)) } returns SystemDeleteOutcome.Completed(listOf(1L), listOf(2L))
        val requests = requests()
        val results = results(requests)

        requests.delete(listOf(1L, 2L))
        runCurrent()

        assertNull(requests.pending.value)
        assertEquals(listOf(DeviceDeleteResult.Finished(deleted = 1, failed = 1)), results)
    }

    @Test
    fun `granted consent walks the per-file chain and reports the whole request`() = runTest {
        coEvery { bin.deleteFromDevice(listOf(1L, 2L)) } returns
            SystemDeleteOutcome.RequiresConsent(sender, pendingIds = listOf(1L), remainingIds = listOf(2L))
        coEvery { bin.deleteFromDevice(listOf(2L)) } returns
            SystemDeleteOutcome.RequiresConsent(sender, pendingIds = listOf(2L), remainingIds = emptyList())
        val requests = requests()
        val results = results(requests)

        requests.delete(listOf(1L, 2L))
        runCurrent()
        requests.onConsentLaunched()
        assertTrue(requests.pending.value!!.launched)
        requests.onConsentResult(granted = true)
        runCurrent()
        assertEquals(listOf(2L), requests.pending.value?.songIds)
        requests.onConsentResult(granted = true)
        runCurrent()

        coVerify { bin.onDeleteConsent(listOf(1L), true) }
        coVerify { bin.onDeleteConsent(listOf(2L), true) }
        assertNull(requests.pending.value)
        assertEquals(listOf(DeviceDeleteResult.Finished(deleted = 2, failed = 0)), results)
    }

    @Test
    fun `declined consent keeps the files and a request made while a prompt is open is dropped`() = runTest {
        coEvery { bin.deleteFromDevice(any()) } returns
            SystemDeleteOutcome.RequiresConsent(sender, pendingIds = listOf(1L), remainingIds = emptyList())
        val requests = requests()
        val results = results(requests)

        requests.delete(listOf(1L))
        runCurrent()
        val first = requests.pending.value
        requests.delete(listOf(3L))
        runCurrent()
        assertNotNull(first)
        assertEquals(first, requests.pending.value)

        requests.onConsentResult(granted = false)
        runCurrent()

        coVerify { bin.onDeleteConsent(listOf(1L), false) }
        coVerify(exactly = 0) { bin.deleteFromDevice(listOf(3L)) }
        assertEquals(listOf(DeviceDeleteResult.Declined), results)
    }

    @Test
    fun `a file that stays after consent is reported as failed`() = runTest {
        coEvery { bin.deleteFromDevice(listOf(1L, 2L)) } returns
            SystemDeleteOutcome.RequiresConsent(sender, pendingIds = listOf(1L, 2L), remainingIds = emptyList(), deletedIds = listOf(3L))
        coEvery { bin.onDeleteConsent(listOf(1L, 2L), true) } returns listOf(2L)
        val requests = requests()
        val results = results(requests)

        requests.delete(listOf(1L, 2L))
        runCurrent()
        requests.onConsentResult(granted = true)
        runCurrent()

        assertEquals(listOf(DeviceDeleteResult.Finished(deleted = 2, failed = 1)), results)
    }
}
