package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.LastFmAlbumInfo
import com.tanos.inami.model.LastFmArtistInfo
import com.tanos.inami.model.LastFmHomeFeed
import com.tanos.inami.model.LastFmSimilarArtist
import com.tanos.inami.model.LastFmSimilarTrack
import com.tanos.inami.model.LastFmTrackInfo
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.model.LastFmSignalBundle
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.model.Scrobble
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface LastFmRepository {
    suspend fun recommendationSignals(seed: RecommendationSeed? = null): LastFmSignalBundle = LastFmSignalBundle()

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

    fun observePendingScrobbleCount(): Flow<Int> = flowOf(0)

    suspend fun trackInfo(artist: String, title: String): LastFmTrackInfo? = null

    suspend fun artistInfo(artist: String): LastFmArtistInfo? = null

    suspend fun albumInfo(artist: String, album: String): LastFmAlbumInfo? = null

    suspend fun similarTracks(artist: String, title: String, limit: Int = 50): List<LastFmSimilarTrack> = emptyList()

    suspend fun similarArtists(artist: String, limit: Int = 30): List<LastFmSimilarArtist> = emptyList()

    suspend fun artistTopTracks(artist: String, limit: Int = 10): List<LastFmTrackPlayCount> = emptyList()

    suspend fun setLoved(artist: String, title: String, loved: Boolean): InamiResult<Unit> = InamiResult.Success(Unit)

    fun observeHomeFeed(): Flow<LastFmHomeFeed> = flowOf(LastFmHomeFeed())

    suspend fun refreshHomeFeed(force: Boolean = false) = Unit
}

data class AuthRequest(
    val token: String,
    val authorizeUrl: String,
)
