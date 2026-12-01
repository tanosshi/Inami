package com.tanos.inami.data.metadata

import com.tanos.inami.data.SourceHealthGate
import com.tanos.inami.data.metadata.fetchers.ArtworkResult
import com.tanos.inami.model.CoverSource
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CoverSearchHealthTest {

    private class RecordingGate(vararg statuses: Pair<String, SourceHealthStatus>) : SourceHealthGate {
        private val bySource = statuses.toMap()
        val races = mutableListOf<Map<String, SourceOutcome>>()

        override fun status(area: String, source: String) = bySource[source] ?: SourceHealthStatus.HEALTHY

        override fun reportRace(area: String, outcomes: Map<String, SourceOutcome>) {
            assertEquals("covers", area)
            races += outcomes
        }
    }

    private fun art(source: String) = ArtworkResult("https://img/$source", source, null)

    @Test
    fun `an off cover source is not asked`() = runBlocking {
        var asked = 0
        val gate = RecordingGate(CoverSource.DEEZER.label to SourceHealthStatus.OFF)
        val found = CoverSearch.first(
            order = listOf(CoverSource.DEEZER, CoverSource.ITUNES),
            race = false,
            lookups = mapOf<CoverSource, suspend () -> ArtworkResult?>(
                CoverSource.DEEZER to { asked++; art("deezer") },
                CoverSource.ITUNES to { art("itunes") },
            ),
            health = gate,
        )

        assertEquals("https://img/itunes", found?.imageUrl)
        assertEquals(0, asked)
        assertEquals(SourceOutcome.USEFUL, gate.races.single()["iTunes"])
    }

    @Test
    fun `a slowed source waits for the others and still reports`() = runBlocking {
        val asked = mutableListOf<String>()
        val gate = RecordingGate(CoverSource.DEEZER.label to SourceHealthStatus.SLOWED)
        val found = CoverSearch.first(
            order = listOf(CoverSource.DEEZER, CoverSource.ITUNES),
            race = false,
            lookups = mapOf<CoverSource, suspend () -> ArtworkResult?>(
                CoverSource.DEEZER to { asked += "deezer"; art("deezer") },
                CoverSource.ITUNES to { asked += "itunes"; null },
            ),
            health = gate,
        )

        assertEquals(listOf("itunes", "deezer"), asked)
        assertEquals("https://img/deezer", found?.imageUrl)
        assertEquals(SourceOutcome.EMPTY, gate.races.single()["iTunes"])
        assertEquals(SourceOutcome.USEFUL, gate.races.single()["Deezer"])
    }

    @Test
    fun `when every source is off they all run anyway`() = runBlocking {
        val gate = RecordingGate(
            CoverSource.DEEZER.label to SourceHealthStatus.OFF,
            CoverSource.ITUNES.label to SourceHealthStatus.OFF,
        )
        val found = CoverSearch.first(
            order = listOf(CoverSource.DEEZER, CoverSource.ITUNES),
            race = false,
            lookups = mapOf<CoverSource, suspend () -> ArtworkResult?>(
                CoverSource.DEEZER to { null },
                CoverSource.ITUNES to { art("itunes") },
            ),
            health = gate,
        )

        assertEquals("https://img/itunes", found?.imageUrl)
    }

    @Test
    fun `a racing source that throws reports a failure`() = runBlocking {
        val gate = RecordingGate()
        val found = CoverSearch.first(
            order = listOf(CoverSource.DEEZER, CoverSource.ITUNES),
            race = true,
            lookups = mapOf<CoverSource, suspend () -> ArtworkResult?>(
                CoverSource.DEEZER to { error("offline") },
                CoverSource.ITUNES to { art("itunes") },
            ),
            health = gate,
        )

        assertEquals("https://img/itunes", found?.imageUrl)
        assertEquals(SourceOutcome.FAILED, gate.races.last()["Deezer"])
    }
}
