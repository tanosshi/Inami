package com.tanos.inami.data

import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class RecommendationRankingTest {
    private val low = RemoteTrack("1", "one", "Low", "Other", backend = StreamSource.NEWPIPE)
    private val high = RemoteTrack("2", "two", "High", "Signal Artist", backend = StreamSource.NEWPIPE)

    @Test
    fun `live radio and analysis ranking promotes cached profile artists`() {
        val profile = ProfileUiState(topArtists = listOf(LastFmArtistPlayCount("Signal Artist", 42)))

        val ranked = rankRemoteRecommendations(listOf(low, high), profile, improvementEnabled = true)

        assertEquals(listOf(high, low), ranked)
    }

    @Test
    fun `disabled improvement preserves provider order`() {
        val profile = ProfileUiState(topArtists = listOf(LastFmArtistPlayCount("Signal Artist", 42)))

        val ranked = rankRemoteRecommendations(listOf(low, high), profile, improvementEnabled = false)

        assertEquals(listOf(low, high), ranked)
    }
}
