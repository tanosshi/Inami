package com.tanos.inami.data.impl

import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.ProfileUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmProfileCacheMergeTest {
    private val cachedRecent = listOf(LastFmRecentTrack(name = "Cached", artist = "Artist"))
    private val cachedTracks = listOf(
        LastFmTrackPlayCount(name = "Cached top", artist = "Artist", playCount = 12),
    )
    private val cached = ProfileUiState(
        avatarUrl = "file:///profiles/cached.img",
        username = "cached-user",
        realName = "Cached Name",
        totalScrobbles = 50,
        recentTracks = cachedRecent,
        topTracks = cachedTracks,
        lastUpdatedEpochMillis = 100,
        isLoggedIn = true,
    )

    @Test
    fun `failed sections preserve cached data and local avatar`() {
        val merged = mergeLastFmProfileState(
            previous = cached,
            accountUsername = "cached-user",
            sections = LastFmProfileSections(totalScrobbles = 75),
            refreshedAtMillis = 200,
        )

        assertEquals("file:///profiles/cached.img", merged.avatarUrl)
        assertEquals(cachedRecent, merged.recentTracks)
        assertEquals(cachedTracks, merged.topTracks)
        assertEquals(75, merged.totalScrobbles)
        assertEquals(200, merged.lastUpdatedEpochMillis)
    }

    @Test
    fun `successful empty section replaces cached list`() {
        val merged = mergeLastFmProfileState(
            previous = cached,
            accountUsername = "cached-user",
            sections = LastFmProfileSections(recentTracks = emptyList()),
            refreshedAtMillis = 200,
        )

        assertTrue(merged.recentTracks.isEmpty())
        assertEquals(cachedTracks, merged.topTracks)
    }

    @Test
    fun `account switch never inherits previous username`() {
        val merged = mergeLastFmProfileState(
            previous = cached,
            accountUsername = "new-user",
            sections = LastFmProfileSections(),
            refreshedAtMillis = 200,
        )

        assertEquals("new-user", merged.username)
        assertTrue(merged.isLoggedIn)
    }
}
