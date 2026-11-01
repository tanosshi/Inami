package com.tanos.inami.di

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.NoSponsorBlock
import com.tanos.inami.model.RecommendationFailure
import com.tanos.inami.model.RecommendationProviderResult
import com.tanos.inami.data.SponsorBlockRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.data.metadata.sources.MetadataPolicy
import com.tanos.inami.network.http.HostGuardMode
import com.tanos.inami.network.http.HostGuardPolicy
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.YouTubeRecommendationMode
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

/** The play build is a local player: online contracts the shared code depends on answer "not available here". */
@Module
@InstallIn(SingletonComponent::class)
object LocalOnlyModule {
    @Provides
    fun provideStreamingRepository(): StreamingRepository = NoStreaming

    @Provides
    fun provideYouTubeMusicRepository(): YouTubeMusicRepository = NoYouTubeMusic

    @Provides
    fun provideSponsorBlockRepository(): SponsorBlockRepository = NoSponsorBlock

    /**
     * iTunes Search's terms only allow use that promotes Apple's store, TheAudioDB's free key doesn't allow app-store
     * builds, and Tumblr isn't a declared source, so the play build never calls them.
     */
    @Provides
    fun provideMetadataPolicy(): MetadataPolicy = MetadataPolicy(
        blockedOptions = setOf(
            MetadataEnricherOption.COVERS_ITUNES,
            MetadataEnricherOption.TAGS_ITUNES,
            MetadataEnricherOption.ARTIST_LOGOS_THEAUDIODB,
            MetadataEnricherOption.ARTIST_IMAGES_TUMBLR,
        ),
    )

    /** Metadata requests and images may only reach hosts an installed plugin or a custom provider declares. */
    @Provides
    fun provideHostGuardPolicy(): HostGuardPolicy = HostGuardPolicy(HostGuardMode.BLOCK)
}

private class NotInThisBuild : UnsupportedOperationException("Online music isn't part of this version of Inami")

private object NoStreaming : StreamingRepository {
    override val isAvailable: Boolean = false

    override fun search(query: String, limit: Int): Flow<InamiResult<List<RemoteTrack>>> =
        flowOf(InamiResult.Success(emptyList()))

    override fun searchArtists(query: String, limit: Int): Flow<InamiResult<List<RemoteArtist>>> =
        flowOf(InamiResult.Success(emptyList()))

    override suspend fun canonicalizeArtistName(name: String): String? = null

    override suspend fun cleanTrackMetadata(track: RemoteTrack): RemoteTrack = track

    override suspend fun albumTracks(artist: String, album: String): List<CatalogTrack> = emptyList()

    override suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult> = InamiResult.Error(NotInThisBuild())

    override suspend fun resolveToSpec(track: RemoteTrack, forceRefresh: Boolean): InamiResult<MediaItemSpec> =
        InamiResult.Error(NotInThisBuild())

    override suspend fun prefetchToSpec(track: RemoteTrack): InamiResult<MediaItemSpec> =
        InamiResult.Error(NotInThisBuild())
}

private object NoYouTubeMusic : YouTubeMusicRepository {
    override val connection: StateFlow<YouTubeMusicConnection> = MutableStateFlow(YouTubeMusicConnection.Disconnected)

    override suspend fun connect(cookieText: String): Result<YouTubeMusicLibrary> = Result.failure(NotInThisBuild())

    override suspend fun refreshLibrary(): Result<YouTubeMusicLibrary> = Result.failure(NotInThisBuild())

    override suspend fun playlistTracks(playlistId: String, preferCache: Boolean): Result<List<RemoteTrack>> =
        Result.failure(NotInThisBuild())

    override suspend fun playlistMetadata(playlistId: String): Result<YouTubeMusicPlaylist> = Result.failure(NotInThisBuild())

    override suspend fun warmPlaylistTracksCache() = Unit

    override suspend fun onStreamingEngineState(enabled: Boolean) = Unit

    override suspend fun searchTrack(query: String): Result<RemoteTrack?> = Result.success(null)

    override suspend fun startRadio(seedVideoId: String, limit: Int): RecommendationProviderResult =
        RecommendationProviderResult.Failure(RecommendationFailure.UNAVAILABLE)

    override suspend fun continueRadio(
        continuation: String,
        mode: YouTubeRecommendationMode,
        limit: Int,
    ): RecommendationProviderResult = RecommendationProviderResult.Failure(RecommendationFailure.UNAVAILABLE)

    override suspend fun addToPlaylist(remotePlaylistId: String, videoIds: List<String>): Result<Map<String, String>> =
        Result.failure(NotInThisBuild())

    override suspend fun removeFromPlaylist(remotePlaylistId: String, setVideoIdByVideoId: Map<String, String>): Result<Int> =
        Result.failure(NotInThisBuild())

    override suspend fun diagnosticReport(): String = "Online music isn't part of this version of Inami."

    override suspend fun disconnect() = Unit
}
