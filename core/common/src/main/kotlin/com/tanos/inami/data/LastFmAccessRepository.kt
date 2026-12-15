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

    suspend fun resume()
}
