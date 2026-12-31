package com.tanos.inami.network.lastfm

import com.tanos.inami.model.LastFmKeySlot
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

class LastFmSigningInterceptor(
    private val configProvider: LastFmConfigProvider,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val slot = original.tag(LastFmKeySlot::class.java)
        val config = if (slot == null) configProvider.current() else configProvider.current(slot)
        val unsignedParams = collectParams(original)
        val apiMethod = unsignedParams["method"].orEmpty().ifBlank { "unknown" }

        val signs = config.sharedSecret.isNotBlank()
        if (config.apiKey.isBlank() || (!signs && belongsToSignIn(apiMethod))) {
            LastFmDebugLog.e(
                stage = "http/$apiMethod",
                message = "Request blocked because API credentials were not loaded. " +
                    "apiKey=${LastFmDebugLog.fingerprint(config.apiKey)}, " +
                    "sharedSecretSet=${config.sharedSecret.isNotBlank()}",
            )
            throw IOException("Last.fm API credentials are missing from this build")
        }

        val params = unsignedParams.toMutableMap().apply {
            put("api_key", config.apiKey)
            if (config.sessionKey != null && requiresSessionKey(apiMethod)) {
                put("sk", config.sessionKey)
            }
        }
        if (signs) params["api_sig"] = LastFmSigner.signature(params, config.sharedSecret)
        val signed = rebuildRequest(original, params)

        LastFmDebugLog.d(
            stage = "http/$apiMethod",
            message = "--> ${signed.method} ${signed.url.scheme}://${signed.url.host}${signed.url.encodedPath} " +
                "params=${LastFmDebugLog.safeParams(params)} " +
                "sessionAttached=${"sk" in params}",
        )

        val startedNanos = System.nanoTime()
        val response = try {
            chain.proceed(signed)
        } catch (error: Throwable) {
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos)
            LastFmDebugLog.e("http/$apiMethod", "<-- network failure after ${elapsedMs}ms", error)
            throw error
        }

        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos)
        val peek = runCatching { response.peekBody(MAX_LOG_BODY_BYTES).string() }
            .onFailure { LastFmDebugLog.w("http/$apiMethod", "Could not read response preview", it) }
            .getOrDefault("")

        LastFmDebugLog.d(
            stage = "http/$apiMethod",
            message = "<-- HTTP ${response.code} in ${elapsedMs}ms " +
                "contentType=${response.body?.contentType()} body=${LastFmDebugLog.safeBody(peek)}",
        )

        val lastFmError = LastFmDebugLog.parseApiError(peek)
        if (lastFmError != null) {
            response.close()
            val exception = LastFmApiException(
                code = lastFmError.code,
                apiMethod = apiMethod,
                apiMessage = lastFmError.message,
            )
            LastFmDebugLog.e("http/$apiMethod", "Last.fm returned an API error", exception)
            throw exception
        }

        return response
    }

    private fun collectParams(request: Request): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val url = request.url
        for (i in 0 until url.querySize) {
            val name = url.queryParameterName(i)
            val value = url.queryParameterValue(i) ?: continue
            if (name in EXCLUDED_FROM_SIGNATURE) continue
            out[name] = value
        }
        (request.body as? FormBody)?.let { body ->
            for (i in 0 until body.size) {
                val name = body.name(i)
                if (name in EXCLUDED_FROM_SIGNATURE) continue
                out[name] = body.value(i)
            }
        }
        return out
    }

    private fun rebuildRequest(original: Request, signedParams: Map<String, String>): Request {
        val isPost = original.method.equals("POST", ignoreCase = true)
        return if (isPost) {
            val form = FormBody.Builder().apply {
                signedParams.forEach { (key, value) -> add(key, value) }
                add("format", "json")
            }.build()
            val cleanUrl = original.url.newBuilder().apply {
                original.url.queryParameterNames.forEach(::removeAllQueryParameters)
            }.build()
            original.newBuilder()
                .url(cleanUrl)
                .post(form)
                .build()
        } else {
            val builder: HttpUrl.Builder = original.url.newBuilder()
            original.url.queryParameterNames.forEach(builder::removeAllQueryParameters)
            signedParams.forEach { (key, value) -> builder.addQueryParameter(key, value) }
            builder.addQueryParameter("format", "json")
            original.newBuilder().url(builder.build()).build()
        }
    }

    internal companion object {
        private const val MAX_LOG_BODY_BYTES = 64L * 1024L
        private val SESSION_REQUIRED_METHODS = setOf(
            "track.scrobble",
            "track.updateNowPlaying",
            "track.love",
            "track.unlove",
        )
        private val EXCLUDED_FROM_SIGNATURE = setOf("format", "callback", "api_sig")

        fun requiresSessionKey(method: String): Boolean = method in SESSION_REQUIRED_METHODS
    }
}

class LastFmApiException(
    val code: Int,
    val apiMethod: String,
    val apiMessage: String,
) : IOException("Last.fm error $code during $apiMethod: $apiMessage")

object LastFmSigner {
    private val HEX = "0123456789abcdef".toCharArray()

    fun signature(params: Map<String, String>, sharedSecret: String): String {
        val input = buildString {
            params.toSortedMap().forEach { (key, value) -> append(key).append(value) }
            append(sharedSecret)
        }
        return md5Hex(input)
    }

    fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val value = byte.toInt() and 0xFF
                append(HEX[value ushr 4]).append(HEX[value and 0x0F])
            }
        }
    }
}
