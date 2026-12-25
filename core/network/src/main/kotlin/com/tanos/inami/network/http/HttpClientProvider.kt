package com.tanos.inami.network.http

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.network.health.ProviderHealthRegistry
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Interceptor
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit

object HttpClientProvider {

    private const val CONNECT_TIMEOUT_SECONDS = 15L
    private const val READ_TIMEOUT_SECONDS = 30L
    private const val WRITE_TIMEOUT_SECONDS = 30L
    private const val CALL_TIMEOUT_SECONDS = 45L

    val providerHealthRegistry = ProviderHealthRegistry()

    fun instrument(builder: OkHttpClient.Builder): OkHttpClient.Builder =
        builder.eventListenerFactory(PerfHttpEvents.FACTORY)

    fun originTaggedCallFactory(client: OkHttpClient, origin: String): Call.Factory =
        Call.Factory { request ->
            client.newCall(request.newBuilder().tag(HttpOriginTag::class.java, HttpOriginTag(origin)).build())
        }

    fun build(
        enableLogging: Boolean = false,
        extraInterceptors: List<Interceptor> = emptyList(),
        rateLimiter: HostRateLimiter? = null,
        dns: ProviderDns? = null,
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(false)
            .apply { if (dns != null) dns(dns) }
            .addInterceptor(UserAgentInterceptor(InamiConstants.USER_AGENT))
            .addNetworkInterceptor(SecureRedirects)
            .addNetworkInterceptor(RedirectHops(providerHealthRegistry))

        extraInterceptors.forEach(builder::addInterceptor)
        builder.addInterceptor(
            BoundedRetryInterceptor(
                healthRegistry = providerHealthRegistry,
                isCaptchaWallHost = { host -> dns?.isCaptchaWallHost(host) == true },
                isPerRequestRefusal = { host, path ->
                    host.endsWith(LASTFM_API_HOST) || dns?.isPerRequestRefusal(host, path) == true
                },
            ),
        )
        // Inside the retry loop so every retry also waits for a permit.
        rateLimiter?.let { builder.addInterceptor(HostRateLimitInterceptor(it)) }

        instrument(builder)
        if (enableLogging) {
            builder.addInterceptor(
                HttpLoggingInterceptor { line ->
                    HttpLoggingInterceptor.Logger.DEFAULT.log(line.replace(SECRET_QUERY, "$1=•••"))
                }.apply { level = HttpLoggingInterceptor.Level.BASIC },
            )
        }
        return builder.build()
    }
}

// Last.fm answers API errors for one method or key (error 33 Pro Required, bad parameters) with HTTP 403: retrying
// them cost three exchanges and opened the circuit for every other Last.fm call.
private const val LASTFM_API_HOST = "audioscrobbler.com"

private val SECRET_QUERY = Regex("(?i)\\b(sk|api_key|api_sig|token|key|password|auth)=[^&\\s]+")

internal class UserAgentInterceptor(private val userAgent: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
        val original = chain.request()
        val request = if (original.header("User-Agent") == null) {
            original.newBuilder().header("User-Agent", userAgent).build()
        } else {
            original
        }
        return chain.proceed(request)
    }
}
