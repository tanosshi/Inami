package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.LastFmAlbumInfo
import com.tanos.inami.model.LastFmArtistInfo
import com.tanos.inami.model.LastFmHomeFeed
import com.tanos.inami.model.LastFmSimilarArtist
import com.tanos.inami.model.LastFmSimilarTrack
import com.tanos.inami.model.LastFmTrackInfo
import com.tanos.inami.model.LastFmPeriod
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.model.LastFmSignalBundle
import com.tanos.inami.model.LastFmTagTaste
import com.tanos.inami.model.LastFmTasteProfile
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

    /** Picture of the account awaiting confirmation when the API key wasn't allowed to read it; can take seconds. */
    suspend fun pendingAccountPicture(): String? = null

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

    /** Tags only: shares the anonymous artist cache and skips the photo fallback [artistInfo] pays for. */
    suspend fun artistTags(artist: String): List<String> = emptyList()

    suspend fun albumInfo(artist: String, album: String): LastFmAlbumInfo? = null

    suspend fun similarTracks(artist: String, title: String, limit: Int = 50): List<LastFmSimilarTrack> = emptyList()

    suspend fun similarArtists(artist: String, limit: Int = 30): List<LastFmSimilarArtist> = emptyList()

    suspend fun artistTopTracks(artist: String, limit: Int = 10): List<LastFmTrackPlayCount> = emptyList()

    suspend fun setLoved(artist: String, title: String, loved: Boolean): InamiResult<Unit> = InamiResult.Success(Unit)

    fun observeHomeFeed(): Flow<LastFmHomeFeed> = flowOf(LastFmHomeFeed())

    suspend fun refreshHomeFeed(force: Boolean = false) = Unit

    suspend fun tasteProfile(force: Boolean = false): LastFmTasteProfile? = null

    /** Taste from one chart period only, so a Home section can follow its own time range. */
    suspend fun tasteProfile(period: LastFmPeriod, force: Boolean): LastFmTasteProfile? = tasteProfile(force)

    suspend fun lovedTracks(limit: Int = 200): List<LastFmTrackPlayCount> = emptyList()

    suspend fun topTracks(period: LastFmPeriod, limit: Int = 100): List<LastFmTrackPlayCount> = emptyList()

    suspend fun topArtists(period: LastFmPeriod, limit: Int = 100): List<com.tanos.inami.model.LastFmArtistPlayCount> = emptyList()

    suspend fun recentScrobbles(limit: Int = 100): List<LastFmRecentTrack> = emptyList()

    suspend fun tagTopTracks(tag: String, limit: Int = 50): List<LastFmTrackPlayCount> = emptyList()

    suspend fun tagTaste(tag: String): LastFmTagTaste = LastFmTagTaste()

    /** Emits [tracks] at once, then again each time missing covers are found through the enabled enrichers. */
    fun coveredTracks(tracks: List<LastFmTrackPlayCount>): Flow<List<LastFmTrackPlayCount>> = flowOf(tracks)

    fun coveredRecent(tracks: List<LastFmRecentTrack>): Flow<List<LastFmRecentTrack>> = flowOf(tracks)

    /** Last.fm only has placeholder artist photos; fills them in through the enabled artist-image sources. */
    fun withArtistPhotos(artists: List<LastFmSimilarArtist>): Flow<List<LastFmSimilarArtist>> = flowOf(artists)
}

data class AuthRequest(
    val token: String,
    val authorizeUrl: String,
)
