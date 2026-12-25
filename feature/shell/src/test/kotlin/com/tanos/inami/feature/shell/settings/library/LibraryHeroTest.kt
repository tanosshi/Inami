package com.tanos.inami.feature.shell.settings.library

import com.tanos.inami.data.ScanState
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryHeroTest {
    private val full = LibraryOverview(songs = 1_200, folders = 2)

    @Test
    fun `a full library that is at rest says nothing`() {
        assertNull(heroNote(full, allowed = true))
        assertNull(heroNote(full.copy(songs = null), allowed = true))
    }

    @Test
    fun `what stops the music from loading comes before what a scan found`() {
        val scanned = full.copy(scan = ScanStep.Finished(added = 3, removed = 0))
        assertEquals(HeroNote.Finished(3, 0), heroNote(scanned, allowed = true))
        assertEquals(HeroNote.LostFolders(1), heroNote(scanned.copy(lostFolders = 1), allowed = true))
        assertEquals(HeroNote.NoAccess, heroNote(scanned.copy(lostFolders = 1), allowed = false))
        assertEquals(HeroNote.NoSongs, heroNote(scanned.copy(songs = 0), allowed = true))
    }

    @Test
    fun `a running scan is shown even without access to the phone's music`() {
        assertEquals(HeroNote.Reading(4, 9), heroNote(full.copy(scan = ScanStep.Reading(4, 9)), allowed = false))
    }

    @Test
    fun `the result of a scan from before the page opened is not told again`() = runTest {
        val done = ScanState.Done(added = 5, updated = 0, removed = 1)
        assertEquals(listOf(ScanStep.Resting), flowOf(done).steps().toList())
        assertEquals(
            listOf(ScanStep.Resting, ScanStep.Reading(0, 0), ScanStep.Reading(5, 5), ScanStep.Finished(5, 1)),
            flowOf(done, ScanState.Scanning(0, 0), ScanState.Scanning(5, 5), done).steps().toList(),
        )
    }
}
