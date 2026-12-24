package com.tanos.inami.data.impl

import androidx.room.Room
import com.tanos.inami.data.EnrichmentMode
import com.tanos.inami.data.EnrichmentRequest
import com.tanos.inami.data.SongInfoState
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.SongInfoCode
import com.tanos.inami.database.SongInfoStateEntity
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomProviderCategory.ARTIST_COVERS
import com.tanos.inami.model.CustomProviderCategory.COMMENTS
import com.tanos.inami.model.CustomProviderCategory.COVERS
import com.tanos.inami.model.CustomProviderCategory.LYRICS
import com.tanos.inami.model.CustomProviderCategory.TAGS
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SongInfoStatesTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), InamiDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val dao = db.songInfoDao()
    private val all = CustomProviderCategory.entries.toSet()

    @After
    fun close() = db.close()

    private suspend fun song(title: String, uri: String = "content://media/$title", artwork: String? = null): Long =
        db.songDao().insert(
            SongEntity(
                mediaUri = uri,
                displayName = title,
                title = title,
                artist = "Artist",
                album = "Album",
                durationMs = 200_000,
                artworkUri = artwork,
            ),
        )

    private suspend fun state(songId: Long, kind: CustomProviderCategory, state: String, at: Long = 10L) =
        dao.upsert(listOf(SongInfoStateEntity(songId, kind.name, state, at)))

    private suspend fun plan(mode: EnrichmentMode, kinds: Set<CustomProviderCategory> = all, askedAt: Long = 1_000L) =
        dao.page(Long.MIN_VALUE, 100)
            .associate { it.songId to it.wantedKinds(EnrichmentRequest(mode, askedAtMillis = askedAt), kinds) }
            .filterValues { it.isNotEmpty() }

    @Test
    fun `a run only touches the kinds that were asked for`() = runBlocking<Unit> {
        val id = song("One")
        db.metadataCacheDao().upsert(MetadataCacheEntity(songId = id, enriched = true))

        assertEquals(mapOf(id to setOf(LYRICS)), plan(EnrichmentMode.MISSING, setOf(LYRICS)))
        assertEquals(mapOf(id to all), plan(EnrichmentMode.MISSING))
    }

    @Test
    fun `what a song already has is never missing`() = runBlocking<Unit> {
        val local = song("Local", artwork = "content://art/1")
        val online = song("Online", uri = "inami-stream:youtube:abc", artwork = "https://thumb")
        db.genreDao().tag(local, "Rock")

        val codes = requireNotNull(dao.codes(local))
        assertEquals(SongInfoCode.FOUND, codes.covers)
        assertEquals(SongInfoCode.FOUND, codes.tags)
        assertEquals(SongInfoCode.UNKNOWN, codes.lyrics)
        // The thumbnail of an upload is no album cover.
        assertEquals(SongInfoCode.UNKNOWN, requireNotNull(dao.codes(online)).covers)
    }

    @Test
    fun `songs without a cover are the person's own that show none`() = runBlocking<Unit> {
        song("Has one", artwork = "content://art/1")
        song("Online", uri = "inami-stream:youtube:abc", artwork = "https://thumb")
        val found = song("Found one")
        state(found, COVERS, SongInfoStateEntity.FOUND)
        val missed = song("Missed")
        state(missed, COVERS, SongInfoStateEntity.NOT_FOUND)
        song("Never looked up")

        assertEquals(2, dao.countWithoutCover())
    }

    @Test
    fun `misses are tried again only on request and only what is missing`() = runBlocking<Unit> {
        val id = song("One")
        db.metadataCacheDao().upsert(MetadataCacheEntity(songId = id, enriched = true))
        state(id, LYRICS, SongInfoStateEntity.NOT_FOUND)
        state(id, COVERS, SongInfoStateEntity.FAILED)
        state(id, TAGS, SongInfoStateEntity.FOUND)

        assertEquals(setOf(COVERS, ARTIST_COVERS, COMMENTS), plan(EnrichmentMode.MISSING)[id])
        assertEquals(setOf(LYRICS, COVERS), plan(EnrichmentMode.MISSES)[id])
        assertEquals(all, plan(EnrichmentMode.EVERYTHING)[id])
    }

    @Test
    fun `resuming skips what the run already looked up`() = runBlocking<Unit> {
        val id = song("One")
        db.metadataCacheDao().upsert(MetadataCacheEntity(songId = id, enriched = true))
        state(id, LYRICS, SongInfoStateEntity.FAILED, at = 2_000L)

        assertEquals(setOf(LYRICS), plan(EnrichmentMode.MISSES, askedAt = 3_000L)[id])
        assertTrue(plan(EnrichmentMode.MISSES, askedAt = 1_000L).isEmpty())
        assertEquals(all - LYRICS, plan(EnrichmentMode.EVERYTHING, askedAt = 1_000L)[id])
    }

    @Test
    fun `automatic runs take new songs only`() = runBlocking<Unit> {
        val old = song("Old")
        db.metadataCacheDao().upsert(MetadataCacheEntity(songId = old, enriched = true))
        assertFalse(dao.hasNewSongs())
        val new = song("New")
        assertTrue(dao.hasNewSongs())

        assertEquals(setOf(new), plan(EnrichmentMode.AUTOMATIC).keys)
        // Title and artist are settled first, because every other source searches by them.
        db.genreDao().tag(new, "Rock")
        assertEquals(setOf(LYRICS, TAGS), plan(EnrichmentMode.AUTOMATIC, setOf(LYRICS, TAGS))[new])
    }

    @Test
    fun `counts agree with the plan and leave out songs that are gone`() = runBlocking<Unit> {
        val complete = song("Complete")
        CustomProviderCategory.entries.forEach { state(complete, it, SongInfoStateEntity.FOUND) }
        val partly = song("Partly")
        state(partly, LYRICS, SongInfoStateEntity.NOT_FOUND)
        state(partly, COVERS, SongInfoStateEntity.FOUND)
        song("Untouched")
        song("Fake", uri = "inami-fake:1")
        listOf(complete, partly).forEach { db.metadataCacheDao().upsert(MetadataCacheEntity(songId = it, enriched = true)) }

        val counts = dao.observeGroups().first().toCounts(setOf(LYRICS, COVERS))
        assertEquals(3, counts.songs)
        assertEquals(1, counts.missing)
        assertEquals(mapOf(LYRICS to 1, COVERS to 1), counts.missingByKind)
        assertEquals(1, counts.missed)
        assertEquals(counts.missing, plan(EnrichmentMode.MISSING, setOf(LYRICS, COVERS)).size)

        val misses = dao.observeMisses(true, true, false, false, false, SongInfoCode.NOT_FOUND, 50).first()
        assertEquals(listOf(partly), misses.map { it.song.id })
        assertEquals(SongInfoState.NOT_FOUND, misses.single().codes.stateOf(LYRICS))
    }

    @Test
    fun `the upgrade keeps what is stored and calls the rest unknown`() = runBlocking<Unit> {
        val id = song("One")
        db.metadataCacheDao().upsert(
            MetadataCacheEntity(songId = id, enriched = true, lyrics = "la", genres = "Rock", artworkUrl = ""),
        )
        dao.markFoundFromCache()

        val codes = requireNotNull(dao.codes(id))
        assertEquals(SongInfoCode.FOUND, codes.lyrics)
        assertEquals(SongInfoCode.FOUND, codes.tags)
        assertEquals(SongInfoCode.UNKNOWN, codes.covers)
        assertTrue(plan(EnrichmentMode.AUTOMATIC).isEmpty())
    }

    @Test
    fun `a new source clears only the misses of its kind`() = runBlocking<Unit> {
        val id = song("One")
        state(id, LYRICS, SongInfoStateEntity.NOT_FOUND)
        state(id, COVERS, SongInfoStateEntity.NOT_FOUND)
        dao.forgetNotFound(LYRICS.name)

        val codes = requireNotNull(dao.codes(id))
        assertEquals(SongInfoCode.UNKNOWN, codes.lyrics)
        assertEquals(SongInfoCode.NOT_FOUND, codes.covers)
    }

    @Test
    fun `a finished lookup tells nothing found from nobody answered`() {
        val rows = songInfoRows(
            stored = MetadataCacheEntity(songId = 1, lyrics = "la", artworkUrl = null),
            hasComments = true,
            kinds = all,
            unanswered = setOf(COVERS, LYRICS),
            nowMs = 5L,
        ).associate { it.kind to it.state }

        assertEquals(SongInfoStateEntity.FOUND, rows[LYRICS.name])
        assertEquals(SongInfoStateEntity.FAILED, rows[COVERS.name])
        assertEquals(SongInfoStateEntity.NOT_FOUND, rows[TAGS.name])
        assertEquals(SongInfoStateEntity.NOT_FOUND, rows[ARTIST_COVERS.name])
        assertEquals(SongInfoStateEntity.FOUND, rows[COMMENTS.name])
    }
}
