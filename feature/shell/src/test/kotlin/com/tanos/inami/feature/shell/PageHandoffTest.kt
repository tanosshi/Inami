package com.tanos.inami.feature.shell

import androidx.compose.runtime.snapshots.Snapshot
import com.tanos.inami.feature.shell.nav.MusicInsight
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.TranslationProgress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PageHandoffTest {
    private val pages = ShellPages()
    private val backStack = TopLevelBackStack(Playlists)
    private val drawn = CompletableDeferred<Unit>()

    private fun TestScope.handoff() = PageHandoff(
        pages = pages,
        backStack = backStack,
        scope = backgroundScope,
        closeOverlays = {
            pages.closeSubpages()
            pages.showSettings = false
            pages.showSearch = false
        },
        awaitDetailDrawn = { drawn.await() },
    )

    private fun TestScope.settle() {
        runCurrent()
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    @Test
    fun `settings stays until the new page is drawn`() = runTest {
        pages.showSettings = true
        val handoff = handoff()

        assertTrue(handoff.open(MusicInsight, ReturnPage.SETTINGS))
        settle()
        assertEquals(MusicInsight, backStack.currentTop)
        assertTrue(pages.showSettings)

        drawn.complete(Unit)
        settle()
        assertFalse(pages.showSettings)
        assertFalse(pages.handingOver)
    }

    @Test
    fun `a second tap during the handoff opens nothing`() = runTest {
        pages.showSettings = true
        val handoff = handoff()

        handoff.open(MusicInsight, ReturnPage.SETTINGS)
        settle()
        assertFalse(handoff.open(TranslationProgress, ReturnPage.SETTINGS))
        drawn.complete(Unit)
        settle()

        assertEquals(listOf(MusicInsight), backStack.detailEntries)
    }

    @Test
    fun `back keeps the page until search covers it`() = runTest {
        pages.showSearch = true
        drawn.complete(Unit)
        val handoff = handoff()
        handoff.open(MusicInsight, ReturnPage.SEARCH)
        settle()
        assertFalse(pages.showSearch)

        assertTrue(handoff.returnToCover())
        settle()
        assertTrue(pages.showSearch)
        assertEquals(MusicInsight, backStack.currentTop)

        pages.searchCovers = true
        settle()
        assertEquals(Playlists, backStack.currentTop)
        assertFalse(handoff.returnToCover())
    }

    @Test
    fun `back during the handoff stays in settings`() = runTest {
        pages.showSettings = true
        pages.settingsCovers = true
        val handoff = handoff()
        handoff.open(MusicInsight, ReturnPage.SETTINGS)
        settle()

        assertTrue(handoff.returnToCover())
        drawn.complete(Unit)
        settle()

        assertTrue(pages.showSettings)
        assertFalse(pages.handingOver)
        assertEquals(Playlists, backStack.currentTop)
    }

    @Test
    fun `reopening while returning keeps the reopened page`() = runTest {
        pages.showSettings = true
        drawn.complete(Unit)
        val handoff = handoff()
        handoff.open(MusicInsight, ReturnPage.SETTINGS)
        settle()
        handoff.returnToCover()
        settle()

        handoff.open(MusicInsight, ReturnPage.SETTINGS)
        settle()
        pages.settingsCovers = true
        settle()

        assertEquals(listOf(MusicInsight), backStack.detailEntries)
        assertFalse(pages.showSettings)
    }

    @Test
    fun `a page with nothing above the tabs opens at once`() = runTest {
        assertTrue(handoff().open(MusicInsight))
        assertEquals(listOf(MusicInsight), backStack.detailEntries)
    }
}
