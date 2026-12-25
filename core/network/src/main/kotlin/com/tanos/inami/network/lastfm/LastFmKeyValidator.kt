package com.tanos.inami.network.lastfm

import com.tanos.inami.model.LastFmKeyCheck
import com.tanos.inami.network.LastFmApi
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

@Singleton
class LastFmKeyValidator @Inject constructor(private val client: OkHttpClient) {

    suspend fun check(credentials: LastFmCredentials): LastFmKeyCheck {
        val params = mapOf("method" to "auth.getToken", "api_key" to credentials.apiKey)
        val url = "${LastFmApi.BASE_URL}2.0/".toHttpUrl().newBuilder()
            .apply { params.forEach { (key, value) -> addQueryParameter(key, value) } }
            .addQueryParameter("api_sig", LastFmSigner.signature(params, credentials.sharedSecret))
            .addQueryParameter("format", "json")
            .build()
        val request = Request.Builder().url(url).header(LastFmGuardInterceptor.PROBE_HEADER, "1").build()
        return try {
            client.newCall(request).await().use { response ->
                val body = response.body?.string().orEmpty()
                val error = LastFmDebugLog.parseApiError(body)
                when {
                    error == null && response.isSuccessful && "\"token\"" in body -> LastFmKeyCheck.Saved
                    error?.code == 10 -> LastFmKeyCheck.InvalidKey
                    error?.code == 13 -> LastFmKeyCheck.BadSecret
                    error?.code == 26 -> LastFmKeyCheck.Suspended
                    error != null -> LastFmKeyCheck.Failed(error.message, apiCode = error.code, httpCode = response.code)
                    else -> LastFmKeyCheck.Failed("Last.fm couldn't check the key. Try again later.", httpCode = response.code)
                }
            }
        } catch (_: IOException) {
            LastFmKeyCheck.Unreachable
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) = continuation.resume(response) { _, _, _ -> response.close() }
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isCancelled) continuation.resumeWith(Result.failure(e))
            }
        })
    }
}
