package com.tanos.inami.data.trim

import org.junit.After
import io.mockk.unmockkStatic
import io.mockk.mockkStatic
import io.mockk.every
import android.util.Log
import kotlinx.coroutines.launch
import com.tanos.inami.database.SongTrimDao
import com.tanos.inami.database.SongTrimEntity
import com.tanos.inami.model.SongTrim
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SongTrimRepositoryImplTest {
    private val dao = object : SongTrimDao {
        val rows = linkedMapOf<Long, SongTrimEntity>()
        var full = false
        override suspend fun all() = rows.values.toList()
        override suspend fun upsert(trims: List<SongTrimEntity>) {
            check(!full) { "disk full" }
            trims.forEach { rows[it.songId] = it }
        }
        override suspend fun delete(songId: Long) {
            rows.remove(songId)
        }
    }
    private val trim = SongTrim(10_000, 50_000, 60_000)

    @After
    fun tearDown() = unmockkStatic(Log::class)

    @Test
    fun `a trim that isn't saved ends with the play`() = runTest {
        val trims = SongTrimRepositoryImpl(dao, backgroundScope)
        trims.set(1, trim, remember = false)
        runCurrent()
        trims.endPlaysExcept(1)
        assertEquals(trim, trims.trims.value[1])
        trims.endPlaysExcept(2)
        assertTrue(trims.trims.value.isEmpty() && dao.rows.isEmpty())
    }

    @Test
    fun `a saved trim outlives plays and restarts until it is forgotten`() = runTest {
        SongTrimRepositoryImpl(dao, backgroundScope).set(1, trim, remember = true)
        runCurrent()
        val restarted = SongTrimRepositoryImpl(dao, backgroundScope)
        runCurrent()
        restarted.endPlaysExcept(null)
        assertEquals(trim, restarted.trims.value[1])

        restarted.set(1, null, remember = false)
        runCurrent()
        assertNull(restarted.trims.value[1])
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `a change made while the saved trims load wins`() = runTest {
        dao.rows[1] = SongTrimEntity(1, 0, 20_000, 60_000, 0)
        val trims = SongTrimRepositoryImpl(dao, backgroundScope)
        trims.set(1, trim, remember = true)
        runCurrent()
        assertEquals(trim, trims.trims.value[1])
        assertEquals(10_000L, dao.rows[1]?.startMs)
    }

    @Test
    fun `a trim that can't be written is reported and no longer counts as saved`() = runTest {
        mockkStatic(Log::class)
        every { Log.w(any<String>(), any<String>(), any<Throwable>()) } returns 0
        val trims = SongTrimRepositoryImpl(dao, backgroundScope)
        val failures = mutableListOf<Long>()
        backgroundScope.launch { trims.failures.collect(failures::add) }
        runCurrent()
        dao.full = true
        trims.set(1, trim, remember = true)
        runCurrent()
        assertEquals(listOf(1L), failures)
        assertTrue(trims.saved.value.isEmpty())
        assertEquals(trim, trims.trims.value[1])

        dao.full = false
        trims.set(1, trim, remember = true)
        runCurrent()
        assertEquals(trim, trims.saved.value[1])
        assertEquals(10_000L, dao.rows[1]?.startMs)
    }

    @Test
    fun `a range over the whole song is no trim and a short one is widened`() {
        assertNull(SongTrim.of(0, 60_000, 60_000))
        assertEquals(SongTrim(55_000, 60_000, 60_000), SongTrim.of(59_000, 60_000, 60_000))
    }
}
