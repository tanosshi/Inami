package com.tanos.inami.remote.backend

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.size.pxOrElse
import com.tanos.inami.remote.host.RemoteArtworkSize
import com.tanos.inami.remote.session.InamiBackendServices
import com.tanos.inami.remote.session.RemoteBackendServices

/**
 * Shows another device's artwork (`inami-remote:` references) through its Remote artwork files, only while
 * that device is the active library and shares artwork. Runs before Coil's engine cache, so logical
 * references never reach the HTTP fetcher.
 */
class RemoteArtworkInterceptor(
    private val active: () -> InamiBackendServices?,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val uri = chain.request.data.toString()
        if (!uri.startsWith("inami-remote:", ignoreCase = true)) return chain.proceed()
        val backend = active() as? RemoteBackendServices
        fun permitted() = backend != null && active() === backend &&
            backend.context.canShowShared { it.artwork }
        fun denied() = ErrorResult(null, chain.request, IllegalStateException("Remote artwork unavailable"))
        if (!permitted()) return denied()
        // Rows draw small thumbnails, so they fetch small files; only the full player asks for large ones.
        val (width, height) = chain.size
        val displayPx = maxOf(width.pxOrElse { -1 }, height.pxOrElse { -1 }).takeIf { it > 0 }
        val local = backend!!.artwork.resolve(uri, RemoteArtworkSize.forDisplay(displayPx)) ?: return denied()
        if (!permitted()) return denied()
        val result = chain.withRequest(chain.request.newBuilder().data(local).build()).proceed()
        return if (permitted()) result else denied()
    }
}
