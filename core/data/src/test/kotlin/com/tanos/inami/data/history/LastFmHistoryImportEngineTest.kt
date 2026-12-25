package com.tanos.inami.data.history

import com.tanos.inami.data.LastFmImportFailure
import com.tanos.inami.data.LastFmImportNetworkPolicy
import com.tanos.inami.database.LastFmHistoryChunkEntity
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmHistoryStagingEntity
import com.tanos.inami.network.LastFmApi
import com.tanos.inami.network.LastFmDateDto
import com.tanos.inami.network.LastFmHistoryNamedDto
import com.tanos.inami.network.LastFmHistoryPageAttrDto
import com.tanos.inami.network.LastFmHistoryResponseDto
import com.tanos.inami.network.LastFmHistoryTrackDto
import com.tanos.inami.network.LastFmHistoryTracksDto
import com.tanos.inami.network.lastfm.LastFmApiException
import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.coVerify
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class LastFmHistoryImportEngineTest {

    @Test
    fun fullImportUsesTimestampCursorAndDeduplicatesInclusiveBoundary() = runTest {
        val api = mockk<LastFmApi>()
        val dao = mockk<LastFmHistoryDao>()
        val archive = mockk<LastFmHistoryArchive>()
        val pacer = mockk<LastFmRequestPacer>()
        val aggregator = mockk<LastFmHistoryAggregator>()
        val requestCount = AtomicInteger()
        val cursors = mutableListOf<Long?>()
        val staged = mutableListOf<LastFmHistoryStagingEntity>()

        coEvery { dao.importFor(USERNAME) } returns null
        coEvery { dao.stagingCount(USERNAME, any()) } returns 0
        coEvery { dao.finalizedRecordCount(USERNAME) } returns 0
        coEvery { dao.chunkCount(USERNAME) } returns 0
        coEvery { dao.finalizedBytes(USERNAME) } returns 0
        coJustRun { dao.upsertImport(any()) }
        coEvery { dao.checkpointPage(any(), any()) } answers {
            secondArg<List<LastFmHistoryStagingEntity>>().also(staged::addAll).size
        }
        coEvery { archive.recover(USERNAME) } returns LastFmHistoryRecoveryReport(0, 0, 0)
        coEvery { archive.eventKeysSince(USERNAME, any()) } returns emptySet()
        coEvery { archive.verify(USERNAME) } returns LastFmHistoryVerification(true, 3, emptyList())
        coJustRun { aggregator.applyChunk(any(), any()) }
        coJustRun { aggregator.applyPending(any(), any()) }
        coEvery { archive.finalizeNextChunk(any(), any(), any(), any(), any(), any()) } answers {
            chunk(recordCount = staged.size)
        }
        coJustRun { pacer.awaitSlot(any(), any()) }
        coEvery {
            api.getHistoryPage(USERNAME, 200, 1, null, any(), 1)
        } answers {
            cursors += arg<Long?>(4)
            when (requestCount.getAndIncrement()) {
                0 -> Response.success(page(3, 100, 90))
                else -> Response.success(page(3, 90, 80))
            }
        }

        val result = LastFmHistoryImportEngine(api, dao, archive, pacer, aggregator).runFullImport(
            USERNAME,
            LastFmImportNetworkPolicy.ANY,
        )

        assertTrue(result is LastFmImportRunResult.Completed)
        assertEquals(2, requestCount.get())
        assertEquals(90L, cursors[1])
        assertEquals(3, staged.map { it.eventKey }.distinct().size)
        assertEquals(listOf(100L, 90L, 80L), staged.map { it.timestampEpochSec })
    }

    @Test
    fun unreadableRowsAtTheEndOfTheHistoryFinishTheImport() = runTest {
        val api = mockk<LastFmApi>()
        val dao = mockk<LastFmHistoryDao>()
        val archive = mockk<LastFmHistoryArchive>()
        val pacer = mockk<LastFmRequestPacer>()
        val aggregator = mockk<LastFmHistoryAggregator>()
        val requestCount = AtomicInteger()
        val staged = mutableListOf<LastFmHistoryStagingEntity>()
        val states = mutableListOf<String>()

        coEvery { dao.importFor(USERNAME) } returns null
        coEvery { dao.stagingCount(USERNAME, any()) } returns 0
        coEvery { dao.finalizedRecordCount(USERNAME) } returns 0
        coEvery { dao.chunkCount(USERNAME) } returns 0
        coEvery { dao.finalizedBytes(USERNAME) } returns 0
        coEvery { dao.upsertImport(any()) } answers { states += firstArg<com.tanos.inami.database.LastFmHistoryImportEntity>().state }
        coEvery { dao.checkpointPage(any(), any()) } answers {
            secondArg<List<LastFmHistoryStagingEntity>>().also(staged::addAll).size
        }
        coEvery { archive.recover(USERNAME) } returns LastFmHistoryRecoveryReport(0, 0, 0)
        coEvery { archive.eventKeysSince(USERNAME, any()) } returns emptySet()
        coEvery { archive.verify(USERNAME) } returns LastFmHistoryVerification(true, 2, emptyList())
        coJustRun { aggregator.applyChunk(any(), any()) }
        coJustRun { aggregator.applyPending(any(), any()) }
        coEvery { archive.finalizeNextChunk(any(), any(), any(), any(), any(), any()) } answers {
            chunk(recordCount = staged.size)
        }
        coJustRun { pacer.awaitSlot(any(), any()) }
        coEvery { api.getHistoryPage(USERNAME, 200, 1, null, any(), 1) } answers {
            when (requestCount.getAndIncrement()) {
                0 -> Response.success(page(4, 100, 90))
                else -> Response.success(page(4, 0, 0))
            }
        }

        val result = LastFmHistoryImportEngine(api, dao, archive, pacer, aggregator).runFullImport(
            USERNAME,
            LastFmImportNetworkPolicy.ANY,
        )

        assertTrue(result is LastFmImportRunResult.Completed)
        assertEquals(2, staged.size)
        assertTrue(LastFmHistoryImportEngine.STATE_FAILED !in states)
    }

    @Test
    fun whatLastFmAnswersIsNotTakenForALostConnection() = runTest {
        val failures = mapOf(10 to LastFmImportFailure.INVALID_API_KEY, 33 to LastFmImportFailure.PRO_REQUIRED)
        failures.forEach { (code, expected) ->
            val api = mockk<LastFmApi> {
                coEvery { getHistoryPage(any(), any(), any(), any(), any(), any()) } throws LastFmApiException(code, "user.getRecentTracks", "refused")
            }
            val dao = mockk<LastFmHistoryDao>(relaxed = true) { coEvery { importFor(USERNAME) } returns null }
            val archive = mockk<LastFmHistoryArchive>(relaxed = true) {
                coEvery { recover(USERNAME) } returns LastFmHistoryRecoveryReport(0, 0, 0)
            }

            val result = LastFmHistoryImportEngine(api, dao, archive, mockk(relaxed = true), mockk(relaxed = true))
                .runFullImport(USERNAME, LastFmImportNetworkPolicy.ANY)

            assertEquals(LastFmImportRunResult.Failed(expected, canResume = false), result)
            coVerify(exactly = 1) { api.getHistoryPage(any(), any(), any(), any(), any(), any()) }
        }
    }

    @Test
    fun repeatedBoundaryMovesCursorBackOneSecond() {
        assertEquals(99L, TimestampCursor.next(100, 100, repeatedBoundaryOnly = false))
        assertEquals(99L, TimestampCursor.next(101, 100, repeatedBoundaryOnly = true))
        assertEquals(90L, TimestampCursor.next(100, 90, repeatedBoundaryOnly = false))
    }

    private fun page(total: Long, vararg timestamps: Long) = LastFmHistoryResponseDto(
        recenttracks = LastFmHistoryTracksDto(
            tracks = timestamps.map { timestamp ->
                LastFmHistoryTrackDto(
                    name = "Track $timestamp",
                    artist = LastFmHistoryNamedDto(text = "Artist"),
                    album = LastFmHistoryNamedDto(text = "Album"),
                    date = LastFmDateDto(timestamp.toString()),
                )
            },
            attr = LastFmHistoryPageAttrDto(
                user = USERNAME,
                page = "1",
                perPage = "200",
                totalPages = "1",
                total = total.toString(),
            ),
        ),
    )

    private fun chunk(recordCount: Int) = LastFmHistoryChunkEntity(
        username = USERNAME,
        accountHash = LastFmHistoryArchive.accountHash(USERNAME),
        generation = 1,
        chunkIndex = 1,
        fileName = LastFmHistoryArchive.chunkFileName(1),
        formatVersion = 1,
        recordCount = recordCount,
        minimumTimestampEpochSec = 80,
        maximumTimestampEpochSec = 100,
        firstCursorEpochSec = 100,
        lastCursorEpochSec = 80,
        compressedBytes = 100,
        sha256 = "0".repeat(64),
        createdAtEpochMs = 1,
        aggregateVersion = 0,
        finalized = true,
    )

    private companion object {
        const val USERNAME = "tanosshi"
    }
}
