package com.tanos.inami.network.lastfm

import com.tanos.inami.network.LastFmApi
import com.tanos.inami.network.http.BoundedRetryInterceptor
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
        LastFmDebugLog.i(
            stage = "factory",
            message = "Creating Last.fm API: baseUrl=${LastFmApi.BASE_URL}, baseInterceptors=${baseOkHttp.interceptors.size}",
        )

        // Signing turns Last.fm's error answers into LastFmApiException. Outside the retry loop, the loop still sees the
        // HTTP 403 of a refused method (error 33 Pro Required) and returns it as is: appended last, the exception
        // read as a network failure, was retried three times and cooled down every other Last.fm call.
        val signedClient = baseOkHttp.newBuilder()
            .apply {
                val signing = LastFmSigningInterceptor(configProvider)
                val retryLoop = interceptors().indexOfFirst { it is BoundedRetryInterceptor }
                if (retryLoop >= 0) interceptors().add(retryLoop, signing) else addInterceptor(signing)
            }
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
