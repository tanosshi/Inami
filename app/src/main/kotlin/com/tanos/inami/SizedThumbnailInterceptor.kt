package com.tanos.inami

import coil3.intercept.Interceptor
import com.tanos.inami.designsystem.artwork.PlaylistCollage
import coil3.request.ImageResult
import coil3.size.pxOrElse

internal class SizedThumbnailInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        // A collage carries its tiles encoded in its own URL; each tile is sized when the collage loads it.
        if (url.startsWith(PlaylistCollage.SCHEME)) return chain.proceed()
        val suffix = SUFFIXES.firstOrNull(url::endsWith) ?: return chain.proceed()
        val (width, height) = chain.size
        val displayPx = maxOf(width.pxOrElse { Int.MAX_VALUE }, height.pxOrElse { Int.MAX_VALUE })
        val bucket = BUCKETS.firstOrNull { displayPx <= it } ?: return chain.proceed()
        val base = url.removeSuffix(suffix)
        val sized = if (suffix.startsWith("w")) "${base}w$bucket-h$bucket-l90-rj" else "${base}s$bucket-c-k-c0x00ffffff-no-rj"
        return chain.withRequest(chain.request.newBuilder().data(sized).build()).proceed()
    }

    private companion object {
        // 1200 px playlist covers shrink too in small slots; the full size only loads where it is shown big.
        val SUFFIXES = listOf(544, 1200).flatMap { listOf("w$it-h$it-l90-rj", "s$it-c-k-c0x00ffffff-no-rj") }
        val BUCKETS = intArrayOf(120, 240, 360, 544)
    }
}
