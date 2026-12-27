package com.tanos.inami.data

import com.tanos.inami.model.DiscordPresenceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

interface DiscordPresenceRepository {
    val state: StateFlow<DiscordPresenceState>

    fun attach(scope: CoroutineScope)

    /** Starts a sign-in and returns Discord's consent page; the answer comes back through [completeSignIn]. */
    suspend fun beginSignIn(): String

    fun completeSignIn(redirectUri: String)

    fun cancelSignIn()

    fun signOut()

    fun setEnabled(enabled: Boolean)

    /** While on, every new cover's address goes to public image checkers before Discord gets it. */
    fun setFilterNsfwCovers(enabled: Boolean)

    fun retry()
}
