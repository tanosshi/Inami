package com.tanos.inami.network.lastfm

import com.tanos.inami.network.LastFmApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

object LastFmApiFactory {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun create(
        configProvider: LastFmConfigProvider,
        baseOkHttp: OkHttpClient,
    ): LastFmApi {
        val config = configProvider.current()
        LastFmDebugLog.i(
            stage = "factory",
            message = "Creating Last.fm API: baseUrl=${LastFmApi.BASE_URL}, " +
                "configured=${config.isConfigured}, apiKey=${LastFmDebugLog.fingerprint(config.apiKey)}, " +
                "baseInterceptors=${baseOkHttp.interceptors.size}",
        )

        val signedClient = baseOkHttp.newBuilder()
            .addInterceptor(LastFmSigningInterceptor(configProvider))
            .build()

        val contentType = "application/json".toMediaType()
        return Retrofit.Builder()
            .baseUrl(LastFmApi.BASE_URL)
            .client(signedClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .validateEagerly(true)
            .build()
            .create(LastFmApi::class.java)
    }
}
