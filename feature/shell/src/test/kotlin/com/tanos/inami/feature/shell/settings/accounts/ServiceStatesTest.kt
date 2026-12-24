package com.tanos.inami.feature.shell.settings.accounts

import com.tanos.inami.model.LastFmKeyProblem
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.provider.ui.ServiceTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServiceStatesTest {
    private val broken = YouTubeMusicConnection.Error("expired")

    @Test
    fun `YouTube works without an account and only asks for one that broke`() {
        assertEquals(NextStep.TURN_ON, youTubeState(false, broken).next)
        assertNull(youTubeState(true, YouTubeMusicConnection.Disconnected).next)
        youTubeState(true, broken).let {
            assertEquals(NextStep.SIGN_IN, it.next)
            assertEquals(ServiceTone.ATTENTION, it.tone)
        }
    }

    @Test
    fun `Spotify offers its sign-in first`() {
        assertEquals(NextStep.SIGN_IN, spotifyState(false, YouTubeMusicConnection.Disconnected).next)
        assertEquals(true, spotifyState(true, YouTubeMusicConnection.Loading).busy)
    }

    @Test
    fun `Last fm asks for a key only from people who are signed in`() {
        val problem = LastFmKeyProblem.entries.first()
        val signedIn = ProfileUiState(isLoggedIn = true, username = "me")
        assertEquals(NextStep.CONNECT, lastFmState(ProfileUiState(), true, problem).next)
        assertEquals(NextStep.ADD_KEY, lastFmState(signedIn, true, problem).next)
        assertEquals("Signed in as me · scrobbling off", lastFmState(signedIn, false, null).line)
    }
}
