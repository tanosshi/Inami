package com.tanos.inami.network.http

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Keeps a redirect from HTTPS on HTTPS. GitHub Pages sends visitors of a custom domain on to `http://`, which Android
 * refuses for this app, while the same address answers over HTTPS.
 */
internal object SecureRedirects : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = secure(chain.proceed(chain.request()))

    fun secure(response: Response): Response {
        if (!response.isRedirect || !response.request.isHttps) return response
        val target = response.header(LOCATION)?.let(response.request.url::resolve) ?: return response
        if (target.isHttps) return response
        return response.newBuilder().header(LOCATION, target.newBuilder().scheme("https").build().toString()).build()
    }

    private const val LOCATION = "Location"
}
