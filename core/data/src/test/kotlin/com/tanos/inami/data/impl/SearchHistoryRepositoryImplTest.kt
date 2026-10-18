package com.tanos.inami.data.impl

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchHistoryRepositoryImplTest {
    @Test
    fun constructionDoesNotTouchStorage() = runTest {
        val fixture = Fixture(this, stored = """["lofi"]""")

        verify(exactly = 0) { fixture.context.getSharedPreferences(any(), any()) }
        assertEquals(listOf("lofi"), fixture.repository.observeRecentSearches().first())
    }

    @Test
    fun writesBeforeLoadApplyOnTopOfPersistedHistory() = runTest {
        val fixture = Fixture(this, stored = """["lofi","jazz","rock"]""")

        fixture.repository.record("  new   query ")
        fixture.repository.record("JAZZ")
        fixture.repository.remove("rock")
        advanceUntilIdle()

        val expected = listOf("JAZZ", "new query", "lofi")
        assertEquals(expected, fixture.repository.observeRecentSearches().first())
        assertEquals("""["JAZZ","new query","lofi"]""", fixture.persisted)
    }

    @Test
    fun clearAfterLoadPersistsEmptyHistory() = runTest {
        val fixture = Fixture(this, stored = """["lofi"]""")
        assertEquals(listOf("lofi"), fixture.repository.observeRecentSearches().first())

        fixture.repository.clear()
        fixture.repository.record("a")
        advanceUntilIdle()

        assertEquals(emptyList<String>(), fixture.repository.observeRecentSearches().first())
        assertEquals("[]", fixture.persisted)
    }

    @Test
    fun corruptStorageFallsBackToEmpty() = runTest {
        val fixture = Fixture(this, stored = "{not json")

        assertEquals(emptyList<String>(), fixture.repository.observeRecentSearches().first())
    }

    private class Fixture(scope: TestScope, stored: String?) {
        var persisted: String? = stored
            private set
        private val written = slot<String>()
        private val editor = mockk<SharedPreferences.Editor> {
            every { putString(any(), capture(written)) } answers { persisted = written.captured; this@mockk }
            every { commit() } returns true
            every { apply() } returns Unit
        }
        private val preferences = mockk<SharedPreferences> {
            every { getString("entries", null) } answers { persisted }
            every { edit() } returns editor
        }
        val context = mockk<Context> {
            every { getSharedPreferences(any(), any()) } returns preferences
        }
        val repository = SearchHistoryRepositoryImpl(
            context = context,
            applicationScope = scope.backgroundScope,
            ioDispatcher = StandardTestDispatcher(scope.testScheduler),
        )
    }
}
