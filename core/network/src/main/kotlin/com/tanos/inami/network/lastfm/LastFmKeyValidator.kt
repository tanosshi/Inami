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

    suspend fun check(credentials: LastFmCredentials): LastFmKeyCheck =
        if (credentials.canSign) checkSigning(credentials) else checkReading(credentials)

    private suspend fun checkReading(credentials: LastFmCredentials): LastFmKeyCheck = try {
        val read = ask(credentials, READ_PROBE)
        when {
            read.error == null && read.successful -> LastFmKeyCheck.Saved(scrobblesOnly = false)
            read.error == null ->
                LastFmKeyCheck.Failed("Last.fm couldn't check the key. Try again later.", httpCode = read.httpCode)
            read.error.code == LASTFM_PRO_REQUIRED -> LastFmKeyCheck.NeedsSecret
            read.error.code == 10 -> LastFmKeyCheck.InvalidKey
            read.error.code == 26 -> LastFmKeyCheck.Suspended
            else -> LastFmKeyCheck.Failed(read.error.message, apiCode = read.error.code, httpCode = read.httpCode)
        }
    } catch (_: IOException) {
        LastFmKeyCheck.Unreachable
    }

    private suspend fun checkSigning(credentials: LastFmCredentials): LastFmKeyCheck = try {
        val accepted = ask(credentials, mapOf("method" to "auth.getToken"))
        when {
            accepted.error == null && accepted.successful && "\"token\"" in accepted.body ->
                LastFmKeyCheck.Saved(scrobblesOnly = scrobblesOnly(credentials))
            accepted.error == null ->
                LastFmKeyCheck.Failed("Last.fm couldn't check the key. Try again later.", httpCode = accepted.httpCode)
            accepted.error.code == 10 -> LastFmKeyCheck.InvalidKey
            accepted.error.code == 13 -> LastFmKeyCheck.BadSecret
            accepted.error.code == 26 -> LastFmKeyCheck.Suspended
            else -> LastFmKeyCheck.Failed(accepted.error.message, apiCode = accepted.error.code, httpCode = accepted.httpCode)
        }
    } catch (_: IOException) {
        LastFmKeyCheck.Unreachable
    }

    /** Signing in works with every key, so this asks for something Last.fm keeps for Pro. Null when the answer says neither. */
    private suspend fun scrobblesOnly(credentials: LastFmCredentials): Boolean? = try {
        val read = ask(credentials, READ_PROBE)
        when {
            read.error?.code == LASTFM_PRO_REQUIRED -> true
            read.error == null && read.successful -> false
            else -> null
        }
    } catch (_: IOException) {
        null
    }

    private class Answer(val httpCode: Int, val successful: Boolean, val body: String) {
        val error = LastFmDebugLog.parseApiError(body)
    }

    private suspend fun ask(credentials: LastFmCredentials, call: Map<String, String>): Answer {
        val params = call + ("api_key" to credentials.apiKey)
        val url = "${LastFmApi.BASE_URL}2.0/".toHttpUrl().newBuilder()
            .apply { params.forEach { (key, value) -> addQueryParameter(key, value) } }
            .apply { if (credentials.canSign) addQueryParameter("api_sig", LastFmSigner.signature(params, credentials.sharedSecret)) }
            .addQueryParameter("format", "json")
            .build()
        val request = Request.Builder().url(url).header(LastFmGuardInterceptor.PROBE_HEADER, "1").build()
        return client.newCall(request).await().use { response ->
            Answer(response.code, response.isSuccessful, response.body?.string().orEmpty())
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

    private companion object {
        val READ_PROBE = mapOf("method" to "tag.getTopTracks", "tag" to "rock", "limit" to "1")
    }
}
