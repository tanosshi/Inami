package com.tanos.inami.data.history

import com.tanos.inami.database.LastFmHistoryChunkEntity
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmHistoryStagingEntity
import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LastFmHistoryArchiveTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val dao = mockk<LastFmHistoryDao>()

    @Test
    fun finalizesTenThousandRecordsAsOneVerifiedGzipChunk() = runTest {
        val staged = records(LastFmHistoryArchive.CHUNK_RECORD_COUNT)
        coEvery {
            dao.stagedRecords(USERNAME, GENERATION, LastFmHistoryArchive.CHUNK_RECORD_COUNT)
        } returns staged
        coJustRun { dao.publishChunk(any(), staged.size) }
        val archive = archive()

        val chunk = archive.finalizeNextChunk(
            username = USERNAME,
            generation = GENERATION,
            chunkIndex = 1,
            allowPartial = false,
            firstCursorEpochSec = staged.first().timestampEpochSec,
            lastCursorEpochSec = staged.last().timestampEpochSec,
        )

        assertNotNull(chunk)
        assertEquals(10_000, chunk?.recordCount)
        assertEquals(64, chunk?.sha256?.length)
        assertTrue(chunk?.compressedBytes ?: 0L > 0L)
        var streamed = 0
        archive.forEachRecord(USERNAME, requireNotNull(chunk)) { streamed++ }
        assertEquals(10_000, streamed)
        coVerify(exactly = 1) { dao.publishChunk(any(), 10_000) }
    }

    @Test
    fun keepsShortTailStagedUntilFinalizationIsAllowed() = runTest {
        val staged = records(137)
        coEvery {
            dao.stagedRecords(USERNAME, GENERATION, LastFmHistoryArchive.CHUNK_RECORD_COUNT)
        } returns staged
        coJustRun { dao.publishChunk(any(), staged.size) }
        val archive = archive()

        assertNull(
            archive.finalizeNextChunk(USERNAME, GENERATION, 1, false, null, null),
        )
        val chunk = archive.finalizeNextChunk(USERNAME, GENERATION, 1, true, null, null)

        assertEquals(137, chunk?.recordCount)
        coVerify(exactly = 1) { dao.publishChunk(any(), 137) }
    }

    @Test(expected = LastFmHistoryStorageException.StorageCapReached::class)
    fun rejectsChunkThatWouldCrossProviderStorageSafetyCap() = runTest {
        val staged = records(4)
        coEvery {
            dao.stagedRecords(USERNAME, GENERATION, LastFmHistoryArchive.CHUNK_RECORD_COUNT)
        } returns staged

        archive(maximumStoredBytes = 1).finalizeNextChunk(
            USERNAME,
            GENERATION,
            1,
            true,
            null,
            null,
        )
    }

    @Test
    fun accountHashSeparatesCaseInsensitiveAccountNames() {
        assertEquals(
            LastFmHistoryArchive.accountHash("Tanosshi"),
            LastFmHistoryArchive.accountHash(" tanosshi "),
        )
        assertTrue(
            LastFmHistoryArchive.accountHash("tanosshi") != LastFmHistoryArchive.accountHash("another"),
        )
    }

    @Test
    fun deleteRemovesOnlySelectedAccountArchiveAndDatabaseRows() = runTest {
        coJustRun { dao.deleteAccount(USERNAME) }
        val root = temporaryFolder.newFolder("lastfm-history")
        val selected = File(root, LastFmHistoryArchive.accountHash(USERNAME)).apply { mkdirs() }
        File(selected, "sensitive").writeText("history")
        val other = File(root, LastFmHistoryArchive.accountHash("other")).apply { mkdirs() }
        File(other, "keep").writeText("history")

        LastFmHistoryArchive(root, dao, minimumFreeBytes = 0).delete(USERNAME)

        assertTrue(!selected.exists())
        assertTrue(other.isDirectory)
        coVerify(exactly = 1) { dao.deleteAccount(USERNAME) }
    }

    private fun archive(maximumStoredBytes: Long = Long.MAX_VALUE) = LastFmHistoryArchive(
        rootDirectory = temporaryFolder.newFolder(),
        dao = dao,
        clock = { 1234L },
        maximumStoredBytes = maximumStoredBytes,
        minimumFreeBytes = 0,
    )

    private fun records(count: Int): List<LastFmHistoryStagingEntity> = List(count) { index ->
        LastFmHistoryStagingEntity(
            username = USERNAME,
            generation = GENERATION,
            requestSequence = (index / 200).toLong(),
            recordSequence = index % 200,
            eventKey = "event-$index",
            timestampEpochSec = 2_000_000_000L - index,
            title = "Track $index",
            artist = "Artist",
            album = "Album",
            trackMbid = null,
            artistMbid = null,
            albumMbid = null,
            lastFmUrl = null,
            loved = index % 7 == 0,
        )
    }

    private companion object {
        const val USERNAME = "tanosshi"
        const val GENERATION = 42L
    }
}
