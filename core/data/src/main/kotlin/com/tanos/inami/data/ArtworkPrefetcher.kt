package com.tanos.inami.data

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.data.metadata.LIST_ARTWORK_PREFETCH_PX
import com.tanos.inami.network.http.NetworkAccessPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ArtworkPrefetcher @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val networkAccessPolicy: NetworkAccessPolicy,
) {
    private val requested = Collections.synchronizedSet(LinkedHashSet<String>())

    fun prefetch(url: String?) {
        val artwork = url?.takeIf { it.startsWith("http") || MusicServerUris.isServer(it) } ?: return
        if (networkAccessPolicy.coversWait || !requested.add(artwork)) return
        if (requested.size > REMEMBERED) synchronized(requested) { requested.remove(requested.first()) }
        SingletonImageLoader.get(context).enqueue(
            ImageRequest.Builder(context).data(artwork).size(LIST_ARTWORK_PREFETCH_PX).build(),
        )
    }

    private companion object {
        const val REMEMBERED = 256
    }
}
