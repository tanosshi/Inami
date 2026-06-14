package com.tanos.inami.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.tanos.inami.playback.audio.GainAudioProcessor
import com.tanos.inami.playback.di.PlaybackHttpClient
import com.tanos.inami.playback.queue.InamiMediaSourceFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

@UnstableApi
class InamiPlayer(
    val exoPlayer: ExoPlayer,
    val gainProcessor: GainAudioProcessor,
)

@UnstableApi
@Singleton
class InamiPlayerFactory @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:PlaybackHttpClient private val okHttpClient: OkHttpClient,
) {

    fun create(): InamiPlayer {
        val gainProcessor = GainAudioProcessor()

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(gainProcessor))
                    .build()
        }.apply {
            // Audio offload is opt-in (default OFF) in DefaultRenderersFactory and we never enable
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                60_000,
                180_000,
                2_000,
                1_000,
            )
            .setBackBuffer(60_000, true)
            .build()

        val exoPlayer = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(InamiMediaSourceFactory(context, okHttpClient))
            .setLoadControl(loadControl)
            .setAudioAttributes(MusicAudioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setSkipSilenceEnabled(false) // toggled from settings by the service
            .setWakeMode(C.WAKE_MODE_NETWORK) // network keeps a wifi lock for streaming items too
            .setPauseAtEndOfMediaItems(false) // gapless: never pause between adjacent items
            .build()

        return InamiPlayer(exoPlayer, gainProcessor)
    }
}
