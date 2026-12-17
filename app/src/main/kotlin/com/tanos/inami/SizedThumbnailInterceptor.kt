package com.tanos.inami

import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.size.pxOrElse

internal class SizedThumbnailInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        if (!url.endsWith(SQUARE_544) && !url.endsWith(CROPPED_544)) return chain.proceed()
        val (width, height) = chain.size
        val displayPx = maxOf(width.pxOrElse { Int.MAX_VALUE }, height.pxOrElse { Int.MAX_VALUE })
        val bucket = BUCKETS.firstOrNull { displayPx <= it } ?: return chain.proceed()
        val sized = when {
            url.endsWith(SQUARE_544) -> url.removeSuffix(SQUARE_544) + "w$bucket-h$bucket-l90-rj"
            else -> url.removeSuffix(CROPPED_544) + "s$bucket-c-k-c0x00ffffff-no-rj"
        }
        return chain.withRequest(chain.request.newBuilder().data(sized).build()).proceed()
    }

    private companion object {
        const val SQUARE_544 = "w544-h544-l90-rj"
        const val CROPPED_544 = "s544-c-k-c0x00ffffff-no-rj"
        val BUCKETS = intArrayOf(120, 240, 360)
    }
}
