package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.model.LastFmSignalBundle
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.Scrobble
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class DesktopLastFmRepository : LastFmRepository {
    override fun observeProfile(): Flow<ProfileUiState> = MutableStateFlow(ProfileUiState())
    override suspend fun requestAuthToken(): InamiResult<AuthRequest> = InamiResult.Error(Exception("Not implemented on Desktop"))
    override suspend fun completeAuth(token: String): InamiResult<LastFmVerification> = InamiResult.Error(Exception("Not implemented on Desktop"))
    override suspend fun confirmAuth(): InamiResult<Unit> = InamiResult.Error(Exception("Not implemented on Desktop"))
    override fun cancelAuth() {}
    override suspend fun refreshProfile(): InamiResult<Unit> = InamiResult.Success(Unit)
    override suspend fun signOut() {}
    override suspend fun updateNowPlaying(scrobble: Scrobble): InamiResult<Unit> = InamiResult.Success(Unit)
    override suspend fun scrobble(scrobble: Scrobble): InamiResult<Unit> = InamiResult.Success(Unit)
    override suspend fun flushPendingScrobbles(): InamiResult<Int> = InamiResult.Success(0)
}
