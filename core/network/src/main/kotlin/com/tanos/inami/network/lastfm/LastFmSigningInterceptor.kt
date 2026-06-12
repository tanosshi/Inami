package com.tanos.inami.network.lastfm

import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import java.security.MessageDigest

class LastFmSigningInterceptor(
    private val configProvider: LastFmConfigProvider,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val config = configProvider.current()
        val original = chain.request()

        // Without credentials we cannot sign; pass through unchanged (the call will 4xx upstream,
        if (!config.isConfigured) return chain.proceed(original)

        val params = collectParams(original)
            .toMutableMap()
            .apply {
                put("api_key", config.apiKey)
                // auth.getToken / auth.getSession must NOT carry an sk (no session yet).
                val method = this["method"].orEmpty()
                if (config.sessionKey != null && method != AUTH_GET_SESSION && method != AUTH_GET_TOKEN) {
                    put("sk", config.sessionKey)
                }
            }

        val signature = LastFmSigner.signature(params, config.sharedSecret)
        params["api_sig"] = signature

        val signed = rebuildRequest(original, params)
        return chain.proceed(signed)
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
        val isPost = !original.method.equals("GET", ignoreCase = true)
        return if (isPost) {
            val form = FormBody.Builder().apply {
                signedParams.forEach { (k, v) -> add(k, v) }
                add("format", "json")
            }.build()
            val cleanUrl = original.url.newBuilder().apply {
                val names = original.url.queryParameterNames.toList()
                names.forEach { removeAllQueryParameters(it) }
            }.build()
            original.newBuilder().url(cleanUrl).method("POST", form as RequestBody).build()
        } else {
            val builder: HttpUrl.Builder = original.url.newBuilder()
            original.url.queryParameterNames.toList().forEach { builder.removeAllQueryParameters(it) }
            signedParams.forEach { (k, v) -> builder.addQueryParameter(k, v) }
            builder.addQueryParameter("format", "json")
            original.newBuilder().url(builder.build()).build()
        }
    }

    private companion object {
        const val AUTH_GET_TOKEN = "auth.getToken"
        const val AUTH_GET_SESSION = "auth.getSession"
        val EXCLUDED_FROM_SIGNATURE = setOf("format", "callback", "api_sig")
    }
}

object LastFmSigner {
    private val HEX = "0123456789abcdef".toCharArray()

    fun signature(params: Map<String, String>, sharedSecret: String): String {
        val sb = StringBuilder()
        params.toSortedMap().forEach { (k, v) -> sb.append(k).append(v) }
        sb.append(sharedSecret)
        return md5Hex(sb.toString())
    }

    fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            hex.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return hex.toString()
    }
}
