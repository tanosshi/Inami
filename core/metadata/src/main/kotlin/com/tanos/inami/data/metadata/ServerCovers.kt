package com.tanos.inami.data.metadata

import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.size.pxOrElse
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.network.servers.MusicServerHttp
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

/** Asks the user's own servers for a cover near the size it is shown at, in a few steps so the caches get reused. */
class ServerCoverInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val uri = chain.request.data.toString()
        if (!MusicServerUris.isServer(uri)) return chain.proceed()
        val (width, height) = chain.size
        val shownPx = maxOf(width.pxOrElse { LARGEST_PX }, height.pxOrElse { LARGEST_PX })
        val url = MusicServerHttp.coverUrl(uri, STEPS_PX.firstOrNull { shownPx <= it } ?: LARGEST_PX) ?: return chain.proceed()
        return chain.withRequest(chain.request.newBuilder().data(url).build()).proceed()
    }

    private companion object {
        const val LARGEST_PX = 1_200
        val STEPS_PX = intArrayOf(160, 320, 640, LARGEST_PX)
    }
}

/** Covers from the user's own servers go through the client that knows the sign-ins, all [others] through theirs. */
class ServerCoverCalls(private val servers: () -> OkHttpClient, private val others: Call.Factory) : Call.Factory {
    override fun newCall(request: Request): Call =
        (if (MusicServerHttp.isMedia(request.url)) servers() else others).newCall(request)
}
