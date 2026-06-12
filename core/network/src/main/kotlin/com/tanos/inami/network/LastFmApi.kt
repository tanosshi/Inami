package com.tanos.inami.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface LastFmApi {
    @GET("/2.0/?method=auth.getToken&format=json")
    suspend fun getToken(): LastFmTokenResponse

    @GET("/2.0/?method=auth.getSession&format=json")
    suspend fun getSession(@Query("token") token: String): LastFmSessionResponse

    @POST("/2.0/?method=auth.getMobileSession&format=json")
    suspend fun getMobileSession(
        @Query("username") username: String,
        @Query("password") password: String,
    ): LastFmSessionResponse

    @GET("/2.0/?method=user.getRecentTracks&format=json")
    suspend fun getRecentTracks(
        @Query("user") user: String,
        @Query("limit") limit: Int = 50,
        @Query("from") fromSec: Long? = null,
    ): LastFmRecentTracksResponse

    @GET("/2.0/?method=user.getInfo&format=json")
    suspend fun getUserInfo(@Query("user") user: String): LastFmUserInfoResponse

    @GET("/2.0/?method=user.getTopArtists&format=json")
    suspend fun getTopArtists(
        @Query("user") user: String,
        @Query("limit") limit: Int = 1,
    ): LastFmTopArtistsResponse

    @POST("/2.0/?method=track.updateNowPlaying&format=json")
    suspend fun updateNowPlaying(
        @Query("artist") artist: String,
        @Query("track") track: String,
        @Query("album") album: String? = null,
    ): LastFmStatusResponse

    @POST("/2.0/?method=track.scrobble&format=json")
    suspend fun scrobble(
        @Query("artist") artist: String,
        @Query("track") track: String,
        @Query("timestamp") timestampSec: Long,
        @Query("album") album: String? = null,
    ): LastFmStatusResponse

    companion object {
        const val BASE_URL = "https://ws.audioscrobbler.com"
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
    val playcount: String? = null,
    @SerialName("artist_count") val artistCount: String? = null,
    @SerialName("album_count") val albumCount: String? = null,
    @SerialName("track_count") val trackCount: String? = null,
    val image: List<LastFmImageDto> = emptyList(),
)

@Serializable
data class LastFmImageDto(
    @SerialName("#text") val url: String = "",
    val size: String = "",
)

@Serializable
data class LastFmTopArtistsResponse(val topartists: LastFmTopArtistsDto)

@Serializable
data class LastFmTopArtistsDto(
    @SerialName("@attr") val attr: LastFmAttrDto? = null,
)

@Serializable
data class LastFmAttrDto(val total: String? = null)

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
    override suspend fun getToken(): LastFmTokenResponse =
        // TODO: replace with the Retrofit-built LastFmApi once an api_key is configured.
        throw NotConfigured

    override suspend fun getSession(token: String): LastFmSessionResponse = throw NotConfigured
    override suspend fun getMobileSession(
        username: String,
        password: String,
    ): LastFmSessionResponse = throw NotConfigured

    override suspend fun getUserInfo(user: String): LastFmUserInfoResponse = throw NotConfigured
    override suspend fun getTopArtists(user: String, limit: Int): LastFmTopArtistsResponse =
        throw NotConfigured

    override suspend fun getRecentTracks(
        user: String,
        limit: Int,
        fromSec: Long?,
    ): LastFmRecentTracksResponse = throw NotConfigured

    override suspend fun updateNowPlaying(
        artist: String,
        track: String,
        album: String?,
    ): LastFmStatusResponse = LastFmStatusResponse(status = "ignored")

    override suspend fun scrobble(
        artist: String,
        track: String,
        timestampSec: Long,
        album: String?,
    ): LastFmStatusResponse = LastFmStatusResponse(status = "ignored")

    private companion object {
        val NotConfigured = IllegalStateException("Last.fm is not configured (no API key/session)")
    }
}
