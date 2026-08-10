package com.tanos.inami.playback

import android.content.Context
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.playback.audio.GainAudioProcessor
import com.tanos.inami.playback.audio.VolumeNormalizationProcessor
import com.tanos.inami.playback.audio.equalizer.EqualizerAnalyzer
import com.tanos.inami.playback.audio.equalizer.EqualizerPlaybackBridge
import com.tanos.inami.playback.audio.equalizer.EqualizerRuntime
import com.tanos.inami.playback.audio.equalizer.ParametricEqualizerAudioProcessor
import com.tanos.inami.playback.di.PlaybackHttpClient
import com.tanos.inami.playback.external.ExternalAudioOutputCoordinator
import com.tanos.inami.playback.external.InamiAudioOutputProvider
import com.tanos.inami.playback.queue.InamiMediaSourceFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

private const val PLAYBACK_TAG = "InamiPlayback"

@UnstableApi
class InamiPlayer(
    val exoPlayer: ExoPlayer,
    val gainProcessor: GainAudioProcessor,
    val volumeNormalizer: VolumeNormalizationProcessor,
    val equalizerProcessor: ParametricEqualizerAudioProcessor,
)

@UnstableApi
@Singleton
class InamiPlayerFactory @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:PlaybackHttpClient private val okHttpClient: OkHttpClient,
    private val equalizerRuntime: EqualizerRuntime,
    private val equalizerAnalyzer: EqualizerAnalyzer,
    @Suppress("unused") private val equalizerBridge: EqualizerPlaybackBridge,
    private val externalAudioManager: ExternalAudioManager,
    private val externalAudioOutputCoordinator: ExternalAudioOutputCoordinator,
) {
    private val mediaSourceFactory by lazy {
        InamiMediaSourceFactory(context, okHttpClient)
    }

    fun create(handleAudioFocus: Boolean = true): InamiPlayer {
        val gainProcessor = GainAudioProcessor()
        val volumeNormalizer = VolumeNormalizationProcessor()
        val equalizerProcessor = ParametricEqualizerAudioProcessor(
            runtime = equalizerRuntime,
            analyzer = equalizerAnalyzer,
            captureAnalyzer = handleAudioFocus,
        )

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioOutputProvider(
                        InamiAudioOutputProvider(
                            context = context,
                            coordinator = externalAudioOutputCoordinator,
                            externalAudioManager = externalAudioManager,
                            allowDirectOutput = handleAudioFocus,
                        ),
                    )
                    // Order: ReplayGain/preamp, normalization, then user equalizer and safety limiter.
                    .setAudioProcessors(arrayOf(gainProcessor, volumeNormalizer, equalizerProcessor))
                    .build()
        }.apply {
            // Preserve the device decoder when it works, but let Media3 try the next decoder after
            // a genuine vendor-codec initialization failure.
            setEnableDecoderFallback(true)
            // Audio offload is opt-in (default OFF) in DefaultRenderersFactory and we never enable it.
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                10_000,
                180_000,
                500,
                1_000,
            )
            .setBackBuffer(60_000, true)
            .build()

        val exoPlayer = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(MusicAudioAttributes, handleAudioFocus)
            .setHandleAudioBecomingNoisy(handleAudioFocus)
            .setSkipSilenceEnabled(false) // toggled from settings by the service
            .setWakeMode(C.WAKE_MODE_NETWORK) // network keeps a wifi lock for streaming items too
            .setPauseAtEndOfMediaItems(false) // gapless: never pause between adjacent items
            .build()

        exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)

        exoPlayer.addAnalyticsListener(
            GaplessPlaybackLogger(
                playerLabel = if (handleAudioFocus) "primary" else "crossfade",
            ),
        )
        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val name = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> playbackState.toString()
                }
                Log.i(PLAYBACK_TAG, "playbackState=$name")
            }

            override fun onIsLoadingChanged(isLoading: Boolean) {
                Log.i(PLAYBACK_TAG, "isLoading=$isLoading")
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                Log.i(PLAYBACK_TAG, "isPlaying=$isPlaying")
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                Log.i(
                    PLAYBACK_TAG,
                    "mediaItem id=${mediaItem?.mediaId} uri=${mediaItem?.localConfiguration?.uri} reason=$reason",
                )
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(PLAYBACK_TAG, "playerError ${error.errorCodeName}: ${error.message}", error)
            }
        })

        return InamiPlayer(exoPlayer, gainProcessor, volumeNormalizer, equalizerProcessor)
    }
}
