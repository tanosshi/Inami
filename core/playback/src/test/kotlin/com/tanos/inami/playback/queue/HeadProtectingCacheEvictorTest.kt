package com.tanos.inami.playback.queue

import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.test.utils.FakeDataSet
import androidx.media3.test.utils.FakeDataSource
import androidx.test.core.app.ApplicationProvider
import com.tanos.inami.model.CacheLimits
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class HeadProtectingCacheEvictorTest {

    private val songs = listOf("a", "b", "c", "d", "e")
    private val dataSet = FakeDataSet().apply { songs.forEach { setRandomData(it, SONG_BYTES) } }
    private lateinit var directory: File
    private lateinit var cache: SimpleCache

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("stream-cache").toFile()
    }

    @After
    fun tearDown() {
        cache.release()
        directory.deleteRecursively()
    }

    @Test
    fun `a full cache drops tails before the openings of older songs`() {
        open(HeadProtectingCacheEvictor(maxBytes = 10_000, headBytes = 1_000, headBudgetBytes = 3_000))

        songs.take(4).forEach(::playWithPreloadedHead)

        assertTrue(cache.isCached("a", 0, HEAD_BYTES.toLong()))
        assertFalse(cache.isCached("a", HEAD_BYTES.toLong(), (SONG_BYTES - HEAD_BYTES).toLong()))
        assertTrue(cache.isCached("d", 0, SONG_BYTES.toLong()))
        assertTrue(cache.cacheSpace <= 10_000)
    }

    @Test
    fun `openings past the budget age out like anything else`() {
        open(HeadProtectingCacheEvictor(maxBytes = 7_000, headBytes = 1_000, headBudgetBytes = 1_000))

        songs.forEach(::playWithPreloadedHead)

        assertTrue(cache.isCached("a", 0, HEAD_BYTES.toLong()))
        assertTrue(cache.isCached("b", 0, HEAD_BYTES.toLong()))
        assertFalse(cache.isCached("c", 0, HEAD_BYTES.toLong()))
        assertTrue(cache.cacheSpace <= 7_000)
    }

    @Test
    fun `heads alone never hold the cache above its limit`() {
        open(HeadProtectingCacheEvictor(maxBytes = 1_500, headBytes = 1_000, headBudgetBytes = 10_000))

        songs.forEach { write(it, 0, HEAD_BYTES) }

        assertTrue(cache.cacheSpace <= 1_500)
        assertTrue(cache.isCached("e", 0, HEAD_BYTES.toLong()))
    }

    @Test
    fun `a smaller limit applies right away to what is already kept`() {
        val evictor = HeadProtectingCacheEvictor(maxBytes = CacheLimits.NO_LIMIT_BYTES, headBytes = 1_000, headBudgetBytes = 1_000)
        open(evictor)
        songs.forEach(::playWithPreloadedHead)
        assertTrue(cache.cacheSpace == songs.size * SONG_BYTES.toLong())

        evictor.limit(cache, 4_000)

        assertTrue(cache.cacheSpace <= 4_000)
        assertTrue(cache.isCached("e", HEAD_BYTES.toLong(), (SONG_BYTES - HEAD_BYTES).toLong()))
    }

    private fun open(evictor: HeadProtectingCacheEvictor) {
        cache = SimpleCache(directory, evictor, StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext()))
    }

    private fun playWithPreloadedHead(key: String) {
        write(key, 0, HEAD_BYTES)
        write(key, HEAD_BYTES, SONG_BYTES - HEAD_BYTES)
    }

    private fun write(key: String, position: Int, length: Int) {
        val source = CacheDataSource(cache, FakeDataSource(dataSet))
        val spec = DataSpec.Builder().setUri(Uri.parse(key)).setPosition(position.toLong()).setLength(length.toLong()).build()
        CacheWriter(source, spec, null, null).cache()
        Thread.sleep(2)
    }

    private companion object {
        const val SONG_BYTES = 3_000
        const val HEAD_BYTES = 500
    }
}
