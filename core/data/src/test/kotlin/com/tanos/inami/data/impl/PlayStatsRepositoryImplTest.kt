package com.tanos.inami.data.impl

import com.tanos.inami.database.PlayStatsDao
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayStatsRepositoryImplTest {

    @Test
    fun `played song ids include incomplete play events from dao`() = runTest {
        val dao = mockk<PlayStatsDao> {
            every { playedSongIds() } returns flowOf(listOf(7L, 3L))
        }
        val repository = PlayStatsRepositoryImpl(dao, Dispatchers.Unconfined)

        assertEquals(listOf(7L, 3L), repository.observePlayedSongIds().first())
        verify(exactly = 1) { dao.playedSongIds() }
    }
}
