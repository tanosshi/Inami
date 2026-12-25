package com.tanos.inami.data.metadata

import coil3.Extras
import coil3.getExtra
import coil3.intercept.Interceptor
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.ImageResult
import com.tanos.inami.network.http.NetworkAccessPolicy

/** While Data saver holds back covers, pictures come from the phone only: one that was loaded before shows, a new one waits. */
class DataSaverImageInterceptor(private val policy: NetworkAccessPolicy) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        if (!policy.coversWait || request.getExtra(neededNow)) return chain.proceed()
        return chain.withRequest(request.newBuilder().networkCachePolicy(CachePolicy.DISABLED).build()).proceed()
    }
}

private val neededNow = Extras.Key(default = false)

/** For a picture that is part of what the user asked for, such as a cover about to be written into a file. */
fun ImageRequest.Builder.evenWhenSavingData(): ImageRequest.Builder = apply { extras[neededNow] = true }
