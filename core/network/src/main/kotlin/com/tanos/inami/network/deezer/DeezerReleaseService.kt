package com.tanos.inami.network.deezer

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

data class DeezerArtistMatch(val id: Long, val name: String, val pictureUrl: String?)

data class DeezerRelease(
    val id: Long,
    val title: String,
    val coverUrl: String?,
    val releaseDate: String,
    val recordType: String,
)

data class DeezerAlbumMatch(val id: Long, val title: String, val artist: String, val trackCount: Int)

data class DeezerReleaseTrack(val title: String, val artist: String, val durationMs: Long, val position: Int)

@Singleton
class DeezerReleaseService @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    private val api by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(JSON.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(DeezerReleaseApi::class.java)
    }

    suspend fun findArtist(name: String): DeezerArtistMatch? {
        val wanted = name.matchKey()
        if (wanted.isEmpty()) return null
        return api.searchArtists(name, ARTIST_CANDIDATES).data
            .firstOrNull { it.name.matchKey() == wanted }
            ?.let { DeezerArtistMatch(it.id, it.name, it.pictureXl ?: it.pictureMedium) }
    }

    suspend fun releases(artistId: Long, limit: Int = RELEASE_PAGE): List<DeezerRelease> =
        api.artistAlbums(artistId, limit).data.map { album ->
            DeezerRelease(
                id = album.id,
                title = album.title,
                coverUrl = album.coverXl ?: album.coverBig ?: album.coverMedium,
                releaseDate = album.releaseDate.orEmpty(),
                recordType = album.recordType.orEmpty(),
            )
        }

    suspend fun searchAlbums(query: String, limit: Int = ALBUM_CANDIDATES): List<DeezerAlbumMatch> =
        api.searchAlbums(query, limit).data.map { album ->
            DeezerAlbumMatch(album.id, album.title, album.artist?.name.orEmpty(), album.trackCount)
        }

    suspend fun tracks(albumId: Long): List<DeezerReleaseTrack> =
        api.albumTracks(albumId, TRACK_PAGE).data.mapIndexed { index, track ->
            DeezerReleaseTrack(
                title = track.title,
                artist = track.artist?.name.orEmpty(),
                durationMs = track.duration * 1_000L,
                position = track.trackPosition.takeIf { it > 0 } ?: (index + 1),
            )
        }

    private interface DeezerReleaseApi {
        @GET("search/artist")
        suspend fun searchArtists(@Query("q") query: String, @Query("limit") limit: Int): DataPage<ArtistDto>

        @GET("artist/{id}/albums")
        suspend fun artistAlbums(@Path("id") id: Long, @Query("limit") limit: Int): DataPage<AlbumDto>

        @GET("search/album")
        suspend fun searchAlbums(@Query("q") query: String, @Query("limit") limit: Int): DataPage<SearchAlbumDto>

        @GET("album/{id}/tracks")
        suspend fun albumTracks(@Path("id") id: Long, @Query("limit") limit: Int): DataPage<TrackDto>
    }

    @Serializable
    private data class DataPage<T>(val data: List<T> = emptyList())

    @Serializable
    private data class ArtistDto(
        val id: Long,
        val name: String,
        @SerialName("picture_medium") val pictureMedium: String? = null,
        @SerialName("picture_xl") val pictureXl: String? = null,
    )

    @Serializable
    private data class AlbumDto(
        val id: Long,
        val title: String,
        @SerialName("cover_medium") val coverMedium: String? = null,
        @SerialName("cover_big") val coverBig: String? = null,
        @SerialName("cover_xl") val coverXl: String? = null,
        @SerialName("release_date") val releaseDate: String? = null,
        @SerialName("record_type") val recordType: String? = null,
    )

    @Serializable
    private data class SearchAlbumDto(
        val id: Long,
        val title: String,
        @SerialName("nb_tracks") val trackCount: Int = 0,
        val artist: TrackArtistDto? = null,
    )

    @Serializable
    private data class TrackDto(
        val title: String,
        val duration: Long = 0L,
        @SerialName("track_position") val trackPosition: Int = 0,
        val artist: TrackArtistDto? = null,
    )

    @Serializable
    private data class TrackArtistDto(val name: String = "")

    private companion object {
        const val BASE_URL = "https://api.deezer.com/"
        const val ARTIST_CANDIDATES = 5
        const val RELEASE_PAGE = 25
        const val ALBUM_CANDIDATES = 10
        const val TRACK_PAGE = 200
        val JSON = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        fun String.matchKey(): String = lowercase().filter(Char::isLetterOrDigit)
    }
}
