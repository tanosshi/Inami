package com.tanos.inami.network.deezer

import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.network.ArtistSearchService
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import javax.inject.Inject
import javax.inject.Singleton
@Singleton
class DeezerArtistSearchService @Inject constructor(
    private val okHttpClient: OkHttpClient,
) : ArtistSearchService {

    private val api by lazy { Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(JSON.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(DeezerArtistApi::class.java)
    }

    override suspend fun search(query: String, limit: Int): List<RemoteArtist> =
        api.searchArtists(query, (limit * SEARCH_MULTIPLIER).coerceAtLeast(limit))
            .data
            .asSequence()
            .filter { it.name.isNotBlank() }
            .filter { it.bestPicture.isArtistCover() }
            .distinctBy { it.name.trim().lowercase() }
            .map { artist ->
                RemoteArtist(
                    sourceId = "deezer:${artist.id}",
                    name = artist.name.trim(),
                    imageUrl = artist.bestPicture,
                    fans = artist.fans,
                )
            }
            .take(limit)
            .toList()

    private fun String?.isArtistCover(): Boolean =
        !isNullOrBlank() && DEFAULT_ARTIST_IMAGE_HASH !in this

    private interface DeezerArtistApi {
        @GET("search/artist")
        suspend fun searchArtists(
            @Query("q") query: String,
            @Query("limit") limit: Int,
        ): DeezerArtistSearchResponse
    }

    @Serializable
    private data class DeezerArtistSearchResponse(
        val data: List<DeezerArtistDto> = emptyList(),
    )

    @Serializable
    private data class DeezerArtistDto(
        val id: Long,
        val name: String,
        @SerialName("picture_medium") val pictureMedium: String? = null,
        @SerialName("picture_xl") val pictureXl: String? = null,
        @SerialName("nb_fan") val fans: Int = 0,
    ) {
        val bestPicture: String?
            get() = pictureXl ?: pictureMedium
    }

    private companion object {
        const val BASE_URL = "https://api.deezer.com/"
        const val SEARCH_MULTIPLIER = 4
        const val DEFAULT_ARTIST_IMAGE_HASH = "d41d8cd98f00b204e9800998ecf8427e"
        val JSON = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}
