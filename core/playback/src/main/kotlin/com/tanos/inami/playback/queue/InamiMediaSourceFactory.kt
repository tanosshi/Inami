package com.tanos.inami.playback.queue

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.tanos.inami.model.SongSource
import okhttp3.OkHttpClient

@UnstableApi
class InamiMediaSourceFactory(
    context: Context,
    private val okHttpClient: OkHttpClient,
) : MediaSource.Factory {

    private val localDataSourceFactory = DefaultDataSource.Factory(context)

    override fun setDrmSessionManagerProvider(
        provider: androidx.media3.exoplayer.drm.DrmSessionManagerProvider,
    ): MediaSource.Factory = this // DRM not used for local/streamed audio.

    override fun setLoadErrorHandlingPolicy(
        policy: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy,
    ): MediaSource.Factory = this

    override fun getSupportedTypes(): IntArray = intArrayOf(androidx.media3.common.C.CONTENT_TYPE_OTHER)

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val dataSourceFactory = dataSourceFactoryFor(mediaItem)
        return ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
    }

    private fun dataSourceFactoryFor(mediaItem: MediaItem): DataSource.Factory {
        val isStream = MediaItemMapper.sourceOf(mediaItem) == SongSource.STREAM
        if (!isStream) return localDataSourceFactory

        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
        val headers = mediaItem.requestMetadata.extras
            ?.keySet()
            ?.filter { it.startsWith(HEADER_PREFIX) }
            ?.associate { key ->
                key.removePrefix(HEADER_PREFIX) to (mediaItem.requestMetadata.extras?.getString(key) ?: "")
            }
        if (!headers.isNullOrEmpty()) httpFactory.setDefaultRequestProperties(headers)
        return httpFactory
    }

    companion object {
        const val HEADER_PREFIX = "http_header:"
    }
}
