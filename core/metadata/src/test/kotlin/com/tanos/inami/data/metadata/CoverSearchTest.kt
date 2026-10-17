package com.tanos.inami.data.metadata

import com.tanos.inami.data.metadata.fetchers.ArtworkResult
import com.tanos.inami.model.CoverSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoverSearchTest {

    private val order = listOf(CoverSource.ITUNES, CoverSource.DEEZER, CoverSource.COVER_ART_ARCHIVE)
    private fun cover(name: String) = ArtworkResult("https://covers/$name", name, null)

    @Test
    fun `a fast first source answers alone`() = runTest {
        val started = mutableListOf<CoverSource>()
        val result = CoverSearch.first(
            order,
            race = false,
            lookups = order.associateWith { source ->
                suspend {
                    started += source
                    delay(100)
                    cover(source.name)
                }
            },
        )

        assertEquals("ITUNES", result?.source)
        assertEquals(listOf(CoverSource.ITUNES), started)
    }

    @Test
    fun `a slow higher source still wins over a faster lower one`() = runTest {
        val result = CoverSearch.first(
            order,
            race = false,
            lookups = mapOf(
                CoverSource.ITUNES to suspend { delay(2_000); cover("ITUNES") },
                CoverSource.DEEZER to suspend { delay(10); cover("DEEZER") },
            ),
        )

        assertEquals("ITUNES", result?.source)
        assertEquals(2_000L, currentTime)
    }

    @Test
    fun `a slow source that finds nothing hands over to the one already running`() = runTest {
        val result = CoverSearch.first(
            order,
            race = false,
            lookups = mapOf(
                CoverSource.ITUNES to suspend { delay(2_000); null },
                CoverSource.DEEZER to suspend { delay(100); cover("DEEZER") },
                CoverSource.COVER_ART_ARCHIVE to suspend { error("broken source") },
            ),
        )

        assertEquals("DEEZER", result?.source)
        assertEquals(2_000L, currentTime)
    }

    @Test
    fun `a failing first source starts the next one at once`() = runTest {
        val result = CoverSearch.first(
            order,
            race = false,
            lookups = mapOf(
                CoverSource.ITUNES to suspend { error("offline") },
                CoverSource.DEEZER to suspend { delay(100); cover("DEEZER") },
            ),
        )

        assertEquals("DEEZER", result?.source)
        assertEquals(100L, currentTime)
    }

    @Test
    fun `racing keeps the first cover found`() = runTest {
        val result = CoverSearch.first(
            order,
            race = true,
            lookups = mapOf(
                CoverSource.ITUNES to suspend { delay(2_000); cover("ITUNES") },
                CoverSource.DEEZER to suspend { delay(300); cover("DEEZER") },
                CoverSource.COVER_ART_ARCHIVE to suspend { delay(10); null },
            ),
        )

        assertEquals("DEEZER", result?.source)
        assertEquals(300L, currentTime)
    }

    @Test
    fun `nothing found anywhere is a miss`() = runTest {
        assertNull(CoverSearch.first(order, race = false, lookups = order.associateWith { suspend { null } }))
    }
}
