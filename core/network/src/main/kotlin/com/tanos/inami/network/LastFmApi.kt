package com.tanos.inami.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.QueryMap

interface LastFmApi {
    @GET("2.0/?method=auth.getToken&format=json")
    suspend fun getToken(): LastFmTokenResponse

    @GET("2.0/?method=auth.getSession&format=json")
    suspend fun getSession(@Query("token") token: String): LastFmSessionResponse

    @POST("2.0/?method=auth.getMobileSession&format=json")
    suspend fun getMobileSession(
        @Query("username") username: String,
        @Query("password") password: String,
    ): LastFmSessionResponse

    @GET("2.0/?method=user.getRecentTracks&format=json")
    suspend fun getRecentTracks(
        @Query("user") user: String,
        @Query("limit") limit: Int = 50,
        @Query("from") fromSec: Long? = null,
    ): LastFmRecentTracksResponse

    @GET("2.0/?method=user.getRecentTracks&format=json")
    suspend fun getHistoryPage(
        @Query("user") user: String,
        @Query("limit") limit: Int = 200,
        @Query("page") page: Int = 1,
        @Query("from") fromEpochSec: Long? = null,
        @Query("to") toEpochSec: Long? = null,
        @Query("extended") extended: Int = 1,
    ): retrofit2.Response<LastFmHistoryResponseDto>

    @GET("2.0/?method=user.getInfo&format=json")
    suspend fun getUserInfo(@Query("user") user: String): LastFmUserInfoResponse

    @GET("2.0/?method=user.getTopArtists&format=json")
    suspend fun getTopArtists(
        @Query("user") user: String,
        @Query("limit") limit: Int = 5,
        @Query("period") period: String? = null,
    ): LastFmTopArtistsResponse

    @GET("2.0/?method=user.getTopTracks&format=json")
    suspend fun getTopTracks(
        @Query("user") user: String,
        @Query("limit") limit: Int = 5,
        @Query("period") period: String? = null,
    ): LastFmTopTracksResponse

    @GET("2.0/?method=user.getLovedTracks&format=json")
    suspend fun getLovedTracks(
        @Query("user") user: String,
        @Query("limit") limit: Int = 100,
    ): LastFmLovedTracksResponse

    @GET("2.0/?method=track.getInfo&format=json")
    suspend fun getTrackInfo(
        @Query("artist") artist: String,
        @Query("track") track: String,
        @Query("username") username: String? = null,
        @Query("autocorrect") autocorrect: Int = 1,
    ): LastFmTrackInfoResponse

    @GET("2.0/?method=artist.getInfo&format=json")
    suspend fun getArtistInfo(
        @Query("artist") artist: String,
        @Query("username") username: String? = null,
        @Query("autocorrect") autocorrect: Int = 1,
    ): LastFmArtistInfoResponse

    @GET("2.0/?method=album.getInfo&format=json")
    suspend fun getAlbumInfo(
        @Query("artist") artist: String,
        @Query("album") album: String,
        @Query("username") username: String? = null,
        @Query("autocorrect") autocorrect: Int = 1,
    ): LastFmAlbumInfoResponse

    @GET("2.0/?method=track.getSimilar&format=json")
    suspend fun getSimilarTracks(
        @Query("artist") artist: String,
        @Query("track") track: String,
        @Query("limit") limit: Int = 50,
        @Query("autocorrect") autocorrect: Int = 1,
    ): LastFmSimilarTracksResponse

    @GET("2.0/?method=artist.getSimilar&format=json")
    suspend fun getSimilarArtists(
        @Query("artist") artist: String,
        @Query("limit") limit: Int = 30,
        @Query("autocorrect") autocorrect: Int = 1,
    ): LastFmSimilarArtistsResponse

    @GET("2.0/?method=artist.getTopTracks&format=json")
    suspend fun getArtistTopTracks(
        @Query("artist") artist: String,
        @Query("limit") limit: Int = 10,
        @Query("autocorrect") autocorrect: Int = 1,
    ): LastFmArtistTopTracksResponse

    @GET("2.0/?method=tag.getTopTracks&format=json")
    suspend fun getTagTopTracks(
        @Query("tag") tag: String,
        @Query("limit") limit: Int = 50,
    ): LastFmTagTopTracksResponse

    @GET("2.0/?method=user.getTopTags&format=json")
    suspend fun getUserTopTags(
        @Query("user") user: String,
        @Query("limit") limit: Int = 30,
    ): LastFmUserTopTagsResponse

    @POST("2.0/?method=track.love&format=json")
    suspend fun loveTrack(
        @Query("artist") artist: String,
        @Query("track") track: String,
    ): LastFmStatusResponse

    @POST("2.0/?method=track.unlove&format=json")
    suspend fun unloveTrack(
        @Query("artist") artist: String,
        @Query("track") track: String,
    ): LastFmStatusResponse

    @GET("2.0/?method=user.getTopAlbums&format=json")
    suspend fun getTopAlbums(
        @Query("user") user: String,
        @Query("limit") limit: Int = 5,
    ): LastFmTopAlbumsResponse

    @POST("2.0/?method=track.updateNowPlaying&format=json")
    suspend fun updateNowPlaying(
        @Query("artist") artist: String,
        @Query("track") track: String,
        @Query("album") album: String? = null,
        @Query("duration") durationSec: Int? = null,
    ): LastFmStatusResponse

    @POST("2.0/?method=track.scrobble&format=json")
    suspend fun scrobble(
        @Query("artist") artist: String,
        @Query("track") track: String,
        @Query("timestamp") timestampSec: Long,
        @Query("album") album: String? = null,
        @Query("duration") durationSec: Int? = null,
        @Query("chosenByUser") chosenByUser: Int? = null,
    ): LastFmScrobbleResponse

    /** Up to 50 scrobbles in one call, keyed `artist[i]`, `track[i]`, `timestamp[i]` and so on. */
    @POST("2.0/?method=track.scrobble&format=json")
    suspend fun scrobbleBatch(@QueryMap tracks: Map<String, String>): LastFmScrobbleResponse

    companion object {
        // Retrofit enforces a trailing slash on base URLs.
        const val BASE_URL = "https://ws.audioscrobbler.com/"
        const val AUTHORIZE_URL = "https://www.last.fm/api/auth/"
    }
}

@Serializable
data class LastFmTokenResponse(val token: String)

@Serializable
data class LastFmSessionResponse(val session: LastFmSessionDto)

@Serializable
data class LastFmSessionDto(
    val name: String,
    val key: String,
)

@Serializable
data class LastFmUserInfoResponse(val user: LastFmUserDto)

@Serializable
data class LastFmUserDto(
    val name: String,
    val realname: String = "",
    val playcount: String? = null,
    val image: List<LastFmImageDto> = emptyList(),
)

@Serializable
data class LastFmImageDto(
    @SerialName("#text") val url: String = "",
    val size: String = "",
)

@Serializable
data class LastFmTextDto(
    @SerialName("#text") val text: String = "",
    val name: String = "",
) {
    fun value(): String = text.ifBlank { name }
}

@Serializable
data class LastFmTopArtistsResponse(val topartists: LastFmTopArtistsDto)

@Serializable
data class LastFmTopArtistsDto(
    val artist: List<LastFmTopArtistDto> = emptyList(),
    @SerialName("@attr") val attr: LastFmTotalAttrDto? = null,
)

@Serializable
data class LastFmTopArtistDto(
    val name: String = "",
    val playcount: String? = null,
    val image: List<LastFmImageDto> = emptyList(),
)

@Serializable
data class LastFmTopTracksResponse(val toptracks: LastFmTopTracksDto)

@Serializable
data class LastFmTopTracksDto(
    val track: List<LastFmTopTrackDto> = emptyList(),
    @SerialName("@attr") val attr: LastFmTotalAttrDto? = null,
)

@Serializable
data class LastFmTopTrackDto(
    val name: String = "",
    val playcount: String? = null,
    val artist: LastFmTextDto = LastFmTextDto(),
    val image: List<LastFmImageDto> = emptyList(),
)

@Serializable
data class LastFmTopAlbumsResponse(val topalbums: LastFmTopAlbumsDto)

@Serializable
data class LastFmTopAlbumsDto(
    val album: List<LastFmTopAlbumDto> = emptyList(),
    @SerialName("@attr") val attr: LastFmTotalAttrDto? = null,
)

@Serializable
data class LastFmTopAlbumDto(
    val name: String = "",
    val playcount: String? = null,
    val artist: LastFmTextDto = LastFmTextDto(),
    val image: List<LastFmImageDto> = emptyList(),
)

@Serializable
data class LastFmTotalAttrDto(val total: String? = null)

@Serializable
data class LastFmStatusResponse(val status: String? = null)

@Serializable
data class LastFmRecentTracksResponse(val recenttracks: LastFmRecentTracksDto)

@Serializable
data class LastFmRecentTracksDto(
    @SerialName("track") val tracks: List<LastFmRecentTrackDto> = emptyList(),
    @SerialName("@attr") val attr: LastFmRecentAttrDto? = null,
)

@Serializable
data class LastFmRecentTrackDto(
    val name: String = "",
    val artist: LastFmTextDto = LastFmTextDto(),
    val album: LastFmTextDto = LastFmTextDto(),
    val image: List<LastFmImageDto> = emptyList(),
    val date: LastFmDateDto? = null,
    @SerialName("@attr") val attr: LastFmNowPlayingAttrDto? = null,
)

@Serializable
data class LastFmNowPlayingAttrDto(val nowplaying: String? = null)

@Serializable
data class LastFmDateDto(@SerialName("uts") val uts: String? = null)

@Serializable
data class LastFmRecentAttrDto(val total: String? = null)

class StubLastFmApi : LastFmApi {
    override suspend fun getToken(): LastFmTokenResponse = throw NotConfigured
    override suspend fun getSession(token: String): LastFmSessionResponse = throw NotConfigured
    override suspend fun getMobileSession(username: String, password: String): LastFmSessionResponse = throw NotConfigured
    override suspend fun getUserInfo(user: String): LastFmUserInfoResponse = throw NotConfigured
    override suspend fun getTopArtists(user: String, limit: Int, period: String?): LastFmTopArtistsResponse = throw NotConfigured
    override suspend fun getTopTracks(user: String, limit: Int, period: String?): LastFmTopTracksResponse = throw NotConfigured
    override suspend fun getLovedTracks(user: String, limit: Int): LastFmLovedTracksResponse = throw NotConfigured
    override suspend fun getTrackInfo(artist: String, track: String, username: String?, autocorrect: Int): LastFmTrackInfoResponse =
        throw NotConfigured
    override suspend fun getArtistInfo(artist: String, username: String?, autocorrect: Int): LastFmArtistInfoResponse =
        throw NotConfigured
    override suspend fun getAlbumInfo(artist: String, album: String, username: String?, autocorrect: Int): LastFmAlbumInfoResponse =
        throw NotConfigured
    override suspend fun getSimilarTracks(artist: String, track: String, limit: Int, autocorrect: Int): LastFmSimilarTracksResponse =
        throw NotConfigured
    override suspend fun getSimilarArtists(artist: String, limit: Int, autocorrect: Int): LastFmSimilarArtistsResponse =
        throw NotConfigured
    override suspend fun getArtistTopTracks(artist: String, limit: Int, autocorrect: Int): LastFmArtistTopTracksResponse =
        throw NotConfigured
    override suspend fun getTagTopTracks(tag: String, limit: Int): LastFmTagTopTracksResponse = throw NotConfigured
    override suspend fun getUserTopTags(user: String, limit: Int): LastFmUserTopTagsResponse = throw NotConfigured
    override suspend fun loveTrack(artist: String, track: String): LastFmStatusResponse = LastFmStatusResponse(status = "ignored")
    override suspend fun unloveTrack(artist: String, track: String): LastFmStatusResponse = LastFmStatusResponse(status = "ignored")
    override suspend fun getTopAlbums(user: String, limit: Int): LastFmTopAlbumsResponse = throw NotConfigured
    override suspend fun getRecentTracks(user: String, limit: Int, fromSec: Long?): LastFmRecentTracksResponse =
        throw NotConfigured

    override suspend fun getHistoryPage(
        user: String,
        limit: Int,
        page: Int,
        fromEpochSec: Long?,
        toEpochSec: Long?,
        extended: Int,
    ): retrofit2.Response<LastFmHistoryResponseDto> = throw NotConfigured

    override suspend fun updateNowPlaying(artist: String, track: String, album: String?, durationSec: Int?): LastFmStatusResponse =
        LastFmStatusResponse(status = "ignored")

    override suspend fun scrobble(
        artist: String,
        track: String,
        timestampSec: Long,
        album: String?,
        durationSec: Int?,
        chosenByUser: Int?,
    ): LastFmScrobbleResponse = LastFmScrobbleResponse()

    override suspend fun scrobbleBatch(tracks: Map<String, String>): LastFmScrobbleResponse = LastFmScrobbleResponse()

    private companion object {
        val NotConfigured = UnsupportedOperationException("Last.fm API credentials are not configured")
    }
}
