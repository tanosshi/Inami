package com.tanos.inami.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistResolveMatchingTest {

    @Test
    fun `uploader-hosted track with matching artist and title is confident`() {
        val score = resolveMatchScore(
            wantedArtist = "datfootdive",
            wantedTitle = "Love is Destructive",
            candidateArtist = "datfootdive",
            candidateTitle = "Love is Destructive",
        )
        assertTrue("score $score should be >= 0.75", score >= 0.75)
    }

    @Test
    fun `matching title with noisy uploader name is still confident`() {
        val score = resolveMatchScore(
            wantedArtist = "datfootdive",
            wantedTitle = "Love is Destructive",
            candidateArtist = "datfootdive - Topic",
            candidateTitle = "Love is Destructive (Official Audio)",
        )
        assertTrue("score $score should be >= 0.75", score >= 0.75)
    }

    @Test
    fun `wrong song is rejected`() {
        val score = resolveMatchScore(
            wantedArtist = "datfootdive",
            wantedTitle = "Love is Destructive",
            candidateArtist = "Some Channel",
            candidateTitle = "Completely Different Song",
        )
        assertTrue("score $score should be < 0.75", score < 0.75)
    }

    @Test
    fun `title-only query scores on title alone`() {
        val score = resolveMatchScore(
            wantedArtist = null,
            wantedTitle = "The Day Tokyo-3 Stood Still",
            candidateArtist = "whoever",
            candidateTitle = "The Day Tokyo-3 Stood Still",
        )
        assertTrue("score $score should be >= 0.75", score >= 0.75)
    }

    @Test
    fun `ladder broadens from full query to primary artist to title`() {
        assertEquals(
            listOf("A feat. B some title", "A some title", "some title"),
            resolveQueryLadder("A feat. B some title", artist = "A feat. B", title = "some title"),
        )
    }

    @Test
    fun `a duo keeps its full name as the primary artist`() {
        assertEquals(
            listOf("A & B some title", "some title"),
            resolveQueryLadder("A & B some title", artist = "A & B", title = "some title"),
        )
    }

    @Test
    fun `single-artist ladder has no duplicate primary rung`() {
        assertEquals(
            listOf("A some title", "some title"),
            resolveQueryLadder("A some title", artist = "A", title = "some title"),
        )
    }

    @Test
    fun `no artist means single query`() {
        assertEquals(
            listOf("some title"),
            resolveQueryLadder("some title", artist = null, title = "some title"),
        )
    }
}
