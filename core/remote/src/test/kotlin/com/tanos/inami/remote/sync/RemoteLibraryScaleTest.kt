package com.tanos.inami.remote.sync

import androidx.paging.PagingSource
import com.tanos.inami.model.SortOrder
import com.tanos.inami.remote.cache.RemoteSongCacheEntity
import com.tanos.inami.remote.cache.RemoteSongQuery
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createTestRemoteCacheDatabase
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import com.tanos.inami.remote.transport.RemoteResult
import java.nio.file.Files
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Another device's library at 1k, 10k and 50k songs (G14, FOCUS §86, §144): the first sync, the first page of
 * every sort, scrolling, and search. Budgets are generous so a busy test machine doesn't fail them; they catch
 * whole-library loads and unindexed queries, which are orders of magnitude slower.
 */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteLibraryScaleTest {
    private val directory = Files.createTempDirectory("inami-remote-scale-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val cache = RoomRemoteCacheStore(database.remoteDao())

    @After
    fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    @Test fun aThousandSongs() = check(songs = 1_000, syncBudgetMs = 15_000)

    @Test fun tenThousandSongs() = check(songs = 10_000, syncBudgetMs = 45_000)

    @Test fun fiftyThousandSongs() = check(songs = 50_000, syncBudgetMs = 180_000)

    private fun check(songs: Int, syncBudgetMs: Long) = runBlocking<Unit> {
        val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 7, songCount = songs))
        val transport = FakeRemoteTransport(host)
        val deviceId = host.device.id
        val bootstrap = (transport.connect(RemoteTarget("192.168.1.82", 3001), host.issueCredential()) as RemoteResult.Success).value

        val syncMs = measureTimeMillis {
            val result = RemoteSyncCoordinator(deviceId, transport, cache, clock = { 1L }).synchronize(bootstrap)
            assertTrue("sync failed: $result", result is RemoteResult.Success)
        }
        assertEquals(songs, cache.dao.songCount(deviceId))
        assertTrue("$songs songs synced in $syncMs ms", syncMs < syncBudgetMs)

        for (sort in SortOrder.entries) {
            val source = cache.pagedSongs(deviceId, RemoteSongQuery(sort = sort))
            var page: PagingSource.LoadResult.Page<Int, RemoteSongCacheEntity>? = null
            val firstMs = measureTimeMillis {
                page = source.load(PagingSource.LoadParams.Refresh(null, PAGE, false)) as PagingSource.LoadResult.Page
            }
            assertEquals(PAGE, page!!.data.size)
            assertTrue("$sort first page at $songs songs took $firstMs ms", firstMs < PAGE_BUDGET_MS)
            // Scrolling a few screens stays as quick as the first one.
            repeat(SCROLL_PAGES) {
                val key = page!!.nextKey ?: return@repeat
                val nextMs = measureTimeMillis {
                    page = source.load(PagingSource.LoadParams.Append(key, PAGE, false)) as PagingSource.LoadResult.Page
                }
                assertTrue("$sort page after $key at $songs songs took $nextMs ms", nextMs < PAGE_BUDGET_MS)
            }
            source.invalidate()
        }

        val searchMs = measureTimeMillis { assertTrue(cache.search(deviceId, "Artist 1", 100).isNotEmpty()) }
        assertTrue("search at $songs songs took $searchMs ms", searchMs < SEARCH_BUDGET_MS)
    }

    private companion object {
        const val PAGE = 50
        const val SCROLL_PAGES = 10
        const val PAGE_BUDGET_MS = 1_500L
        const val SEARCH_BUDGET_MS = 3_000L
    }
}
