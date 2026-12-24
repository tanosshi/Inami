package com.tanos.inami.feature.shell.settings.songinfo

import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.SongInfoCounts
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class SongInfoCardStateTest {
    private val covers = setOf(CustomProviderCategory.COVERS)

    private fun card(
        counts: SongInfoCounts? = SongInfoCounts(songs = 10),
        kinds: Set<CustomProviderCategory> = covers,
        scanning: Boolean = false,
        status: EnrichmentStatus = EnrichmentStatus.Idle,
        run: EnrichmentRunSnapshot? = null,
    ) = songInfoCard(counts, kinds, scanning, status, run)

    private fun run(state: EnrichmentRunState) = EnrichmentRunSnapshot(
        runId = "run", state = state, requestedCategories = emptySet(), startedAtMillis = 1, updatedAtMillis = 1,
        completedSongs = 3, totalSongs = 8,
    )

    @Test
    fun `what the page asks for first depends on what is there`() {
        assertEquals(SongInfoCard.Loading, card(counts = null))
        assertEquals(SongInfoCard.NoSongs(adding = false), card(counts = SongInfoCounts()))
        assertEquals(SongInfoCard.NoSongs(adding = true), card(counts = SongInfoCounts(), scanning = true))
        assertEquals(SongInfoCard.NoSources(songs = 10), card(kinds = emptySet()))
        assertEquals(SongInfoCard.Complete(songs = 10, kinds = covers), card())
    }

    @Test
    fun `missing songs come before songs that weren't found`() {
        val counts = SongInfoCounts(
            songs = 10,
            missing = 4,
            missingByKind = mapOf(CustomProviderCategory.COVERS to 4, CustomProviderCategory.LYRICS to 0),
            missed = 2,
        )
        assertEquals(SongInfoCard.Missing(10, 4, mapOf(CustomProviderCategory.COVERS to 4), notFound = 2), card(counts))
        assertEquals(SongInfoCard.NotFound(songs = 10, notFound = 2), card(counts.copy(missing = 0)))
    }

    @Test
    fun `a running lookup takes the place of the counts`() {
        val song = Song(id = 1, title = "Song", artist = "", album = "", durationMs = 1, sourceUri = "file:///song")
        val status = EnrichmentStatus.Processing(song = song, step = "Looking for a cover", completed = 3, total = 8)
        val running = card(status = status, run = run(EnrichmentRunState.RUNNING)) as SongInfoCard.Running
        assertEquals(listOf(3, 8, 1, true), listOf(running.done, running.total, running.active.size, running.canStop))
        assertEquals("a single song can't be stopped", false, (card(status = status) as SongInfoCard.Running).canStop)
    }

    @Test
    fun `after a restart the run shows up before the first song reports`() {
        assertEquals(SongInfoCard.Running(3, 8, emptyList(), canStop = true), card(run = run(EnrichmentRunState.RUNNING)))
        assertEquals(SongInfoCard.Paused(3, 8), card(run = run(EnrichmentRunState.PAUSED)))
        assertEquals(SongInfoCard.Complete(10, covers), card(run = run(EnrichmentRunState.DISMISSED)))
    }

    @Test
    fun `waiting says what it waits for`() {
        fun waiting(cause: EnrichmentStatus.Waiting.Cause, source: String? = null) = card(
            status = EnrichmentStatus.Waiting(reason = "", resumesAtMillis = 40, runId = "run", cause = cause, source = source),
            run = run(EnrichmentRunState.WAITING),
        )
        assertEquals(SongInfoCard.Busy("Deezer", 40, 3, 8), waiting(EnrichmentStatus.Waiting.Cause.BUSY_SOURCE, "Deezer"))
        assertEquals(SongInfoCard.Offline(3, 8), waiting(EnrichmentStatus.Waiting.Cause.OFFLINE))
        assertEquals(SongInfoCard.Running(3, 8, emptyList(), true), waiting(EnrichmentStatus.Waiting.Cause.STARTING))
    }
}
