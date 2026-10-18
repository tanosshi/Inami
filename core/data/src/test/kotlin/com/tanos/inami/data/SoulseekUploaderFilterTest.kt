package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.SoulseekHiddenUploaders
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoulseekUploaderFilterTest {

    private val settings = MutableStateFlow(AppSettings())

    private fun filter(scope: kotlinx.coroutines.CoroutineScope) = SoulseekUploaderFilter(
        settings = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns settings
            coEvery { updateSoulseekHiddenUploaders(any()) } coAnswers {
                val transform = firstArg<(SoulseekHiddenUploaders) -> SoulseekHiddenUploaders>()
                settings.update { it.copy(soulseekHiddenUploaders = transform(it.soulseekHiddenUploaders)) }
            }
        },
        appScope = scope,
    )

    @Test
    fun `blocking hides an uploader whatever the case, and unblocking brings them back`() = runTest {
        val filter = filter(backgroundScope)
        filter.block("uZLaXeSLSKD")
        assertEquals(setOf("uzlaxeslskd"), filter.currentHidden())

        filter.unblock("UZLAXESLSKD")
        assertTrue(filter.currentHidden().isEmpty())
    }

    @Test
    fun `an ignore lasts one hour and blocking replaces it`() = runTest {
        val filter = filter(backgroundScope)
        val before = System.currentTimeMillis()
        filter.ignoreForAnHour("peer")
        val lists = settings.value.soulseekHiddenUploaders
        val until = lists.ignoredUntil.getValue("peer")
        assertTrue(until >= before + SoulseekUploaderFilter.IGNORE_MS)
        assertEquals(setOf("peer"), SoulseekUploaderFilter.hiddenNames(lists, until - 1))
        assertTrue(SoulseekUploaderFilter.hiddenNames(lists, until).isEmpty())

        filter.block("Peer")
        assertTrue(settings.value.soulseekHiddenUploaders.ignoredUntil.isEmpty())
        assertEquals(setOf("Peer"), settings.value.soulseekHiddenUploaders.blocked)
    }

    @Test
    fun `stopping an ignore shows the uploader again before the hour is up`() = runTest {
        val filter = filter(backgroundScope)
        filter.ignoreForAnHour("peer")
        filter.stopIgnoring("PEER")
        assertTrue(filter.currentHidden().isEmpty())
    }
}
