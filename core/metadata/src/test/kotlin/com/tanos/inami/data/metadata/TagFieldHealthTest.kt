package com.tanos.inami.data.metadata

import com.tanos.inami.model.SourceOutcome
import org.junit.Assert.assertEquals
import org.junit.Test

class TagFieldHealthTest {

    @Test
    fun `only sources that ran report, and a dropped call is a failure not an empty answer`() {
        val outcomes = TagFieldHealth.outcomesOf(
            listOf(
                "Last.fm" to TagFieldHealth.Run(ran = true, useful = true),
                "iTunes" to TagFieldHealth.Run(ran = false, useful = false),
                "Discogs" to TagFieldHealth.Run(ran = true, useful = false, conclusive = false),
                "MusicBrainz" to TagFieldHealth.Run(ran = true, useful = false),
            ),
        )
        assertEquals(
            mapOf("Last.fm" to SourceOutcome.USEFUL, "Discogs" to SourceOutcome.FAILED, "MusicBrainz" to SourceOutcome.EMPTY),
            outcomes,
        )
    }
}
