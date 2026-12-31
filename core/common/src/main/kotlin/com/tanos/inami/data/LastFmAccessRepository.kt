package com.tanos.inami.data

import com.tanos.inami.model.LastFmAccessState
import com.tanos.inami.model.LastFmKeyCheck
import com.tanos.inami.model.LastFmKeyPlacement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface LastFmAccessRepository {
    val state: StateFlow<LastFmAccessState>

    val changes: Flow<LastFmAccessState>

    /** Checks the key with Last.fm first. Taking the place of the key that signed in signs out. */
    suspend fun useOwnKey(apiKey: String, sharedSecret: String, placement: LastFmKeyPlacement): LastFmKeyCheck

    suspend fun useBuiltInKey()

    suspend fun removeAddedKey()

    /** Turns "Adapt Inami to me" on, which puts an added key to work. */
    suspend fun startAdapting()

    /**
     * Asks Last.fm whether it accepts the key that signs in, and the other one when there are two. Sends the keys and
     * their signatures, nothing about the person.
     */
    suspend fun checkCurrentKey(): LastFmKeyCheck

    suspend fun resume()
}
