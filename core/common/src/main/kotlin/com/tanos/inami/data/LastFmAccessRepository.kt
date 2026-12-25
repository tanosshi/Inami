package com.tanos.inami.data

import com.tanos.inami.model.LastFmAccessState
import com.tanos.inami.model.LastFmKeyCheck
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface LastFmAccessRepository {
    val state: StateFlow<LastFmAccessState>

    val changes: Flow<LastFmAccessState>

    suspend fun useOwnKey(apiKey: String, sharedSecret: String): LastFmKeyCheck

    suspend fun useBuiltInKey()

    /** Asks Last.fm once whether it accepts the key in use. Sends the key and its signature, nothing about the person. */
    suspend fun checkCurrentKey(): LastFmKeyCheck

    suspend fun resume()
}
