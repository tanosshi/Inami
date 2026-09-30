package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.model.LastFmSignalBundle
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.Scrobble
import kotlinx.coroutines.flow.Flow

interface LastFmRepository {
    suspend fun recommendationSignals(): LastFmSignalBundle = LastFmSignalBundle()

    fun observeProfile(): Flow<ProfileUiState>

    suspend fun requestAuthToken(): InamiResult<AuthRequest>

    suspend fun completeAuth(token: String): InamiResult<LastFmVerification>

    suspend fun confirmAuth(): InamiResult<Unit>

    fun cancelAuth()

    suspend fun refreshProfile(): InamiResult<Unit>

    suspend fun signOut()

    suspend fun updateNowPlaying(scrobble: Scrobble): InamiResult<Unit>

    suspend fun scrobble(scrobble: Scrobble): InamiResult<Unit>

    suspend fun flushPendingScrobbles(): InamiResult<Int>
}

data class AuthRequest(
    val token: String,
    val authorizeUrl: String,
)
