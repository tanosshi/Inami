package com.tanos.inami.playback

import android.content.Context
import android.os.Handler
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.util.EventLogger
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import com.tanos.inami.playback.audio.AudioPipelineMonitor
import com.tanos.inami.playback.audio.DspStage
import com.tanos.inami.playback.audio.dsd.DsdAudioRenderer
import com.tanos.inami.playback.audio.dsd.DsdOutputMode
import com.tanos.inami.playback.audio.dsd.DsdOutputPolicy
import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.playback.audio.PipelineReporter
import com.tanos.inami.playback.audio.DspAudioSink
import com.tanos.inami.playback.audio.FloatPeakGuard
import com.tanos.inami.playback.audio.ImmersiveAudioRenderer
import com.tanos.inami.playback.audio.OutputRatePolicy
import com.tanos.inami.playback.audio.GainAudioProcessor
import com.tanos.inami.playback.audio.VolumeNormalizationProcessor
import com.tanos.inami.playback.audio.equalizer.EqualizerAnalyzer
import com.tanos.inami.playback.audio.equalizer.EqualizerPlaybackBridge
import com.tanos.inami.playback.audio.equalizer.EqualizerRuntime
import com.tanos.inami.playback.audio.equalizer.ParametricEqualizerAudioProcessor
import com.tanos.inami.playback.di.PlaybackHttpClient
import com.tanos.inami.playback.external.ExternalAudioOutputCoordinator
import com.tanos.inami.playback.external.AndroidUsbDriver
import com.tanos.inami.playback.external.ExternalAudioRouteDecision
import com.tanos.inami.playback.external.InamiAudioOutputProvider
import com.tanos.inami.playback.external.UsbSystemVolume
import com.tanos.inami.playback.queue.InamiMediaSourceFactory
import com.tanos.inami.playback.queue.StreamMediaCache
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.log10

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
    private val usbSystemVolume: UsbSystemVolume,
    private val androidUsbDriver: AndroidUsbDriver,
    private val outputRouteMonitor: AndroidOutputRouteMonitor,
    private val pipelineMonitor: AudioPipelineMonitor,
    private val streamMediaCache: StreamMediaCache,
) {
    private val mediaSourceFactory by lazy {
        InamiMediaSourceFactory(context, okHttpClient, streamMediaCache.cache)
    }

    private fun mixerRatePolicy(reportPath: Boolean) = object : OutputRatePolicy {
        private val settings get() = externalAudioOutputCoordinator.snapshot.value.appSettings.externalAudio

        override val quality get() = settings.phoneResamplerQuality

        override fun targetRateHz(format: Format): Int? {
            // Only streams that really reach the DAC skip rate matching; a fallback to Android still gets it.
            // On Android's USB driver the mixer is first asked to run at the stream's own rate.
            when (val route = externalAudioOutputCoordinator.preview(format.sampleRate, format.channelCount)) {
                is ExternalAudioRouteDecision.Direct -> return null
                is ExternalAudioRouteDecision.Android -> if (route.usbDriver && reportPath) {
                    if (androidUsbDriver.prepare(format.sampleRate, format.channelCount, route.reason)) return null
                } else if (reportPath) {
                    androidUsbDriver.release()
                }
                is ExternalAudioRouteDecision.Stop -> Unit
            }
            if (!settings.matchOutputRate) return null
            outputRouteMonitor.refresh()
            return outputRouteMonitor.path.value.route.mixerRateHz
        }

        override fun onPathChanged(sourceRateHz: Int?, deliveredRateHz: Int?, channelCount: Int?) {
            if (!reportPath) return
            outputRouteMonitor.reportStream(sourceRateHz, deliveredRateHz, channelCount)
            Log.i(
                PLAYBACK_TAG,
                "audioPath source=$sourceRateHz delivered=$deliveredRateHz channels=$channelCount " +
                    "route=${outputRouteMonitor.path.value.route}",
            )
        }
    }

    private fun pipelineReporter(
        gain: GainAudioProcessor,
        normalizer: VolumeNormalizationProcessor,
        equalizer: ParametricEqualizerAudioProcessor,
        peakGuard: FloatPeakGuard,
    ) = object : PipelineReporter {
        override val levelsObserved: Boolean get() = pipelineMonitor.levelsObserved

        override fun onDecodedFormat(pcmEncoding: Int) = pipelineMonitor.onDecodedFormat(pcmEncoding)

        override fun onDsp() = pipelineMonitor.onDsp(
            DspStage(
                gainDb = if (gain.isTransparent) 0f else (20 * log10(gain.currentFactor.toDouble())).toFloat(),
                normalization = !normalizer.isTransparent,
                equalizer = !equalizer.isTransparent,
                peakGuard = !peakGuard.isTransparent,
            ),
        )

        override fun onLevels(peaks: FloatArray, rms: FloatArray, channels: Int, clippedSamples: Long) {
            pipelineMonitor.onLevels(peaks, rms, channels, clippedSamples)
            onDsp()
        }
    }

    private fun dsdPolicy(allowDop: Boolean) = DsdOutputPolicy { format ->
        val external = externalAudioOutputCoordinator.snapshot.value.appSettings.externalAudio
        val direct = externalAudioOutputCoordinator.directOutputExpected()
        if (allowDop && direct && external.dsdNativeDop &&
            externalAudioOutputCoordinator.supportsDop(format.sampleRate, format.channelCount)
        ) {
            DsdOutputMode.Dop
        } else {
            val preference = if (direct) {
                externalAudioOutputCoordinator.supportProfile.value.effectiveDsdPcmRate(external.dsdPcmRate)
            } else {
                external.phoneDsdPcmRate
            }
            DsdOutputMode.Pcm(
                rateHz = Dsd.pcmRateHz(format.sampleRate, preference),
                boost = if (direct) external.dsdBoost else external.phoneDsdBoost,
            )
        }
    }

    fun create(handleAudioFocus: Boolean = true): InamiPlayer {
        val gainProcessor = GainAudioProcessor()
        val volumeNormalizer = VolumeNormalizationProcessor()
        val equalizerProcessor = ParametricEqualizerAudioProcessor(
            runtime = equalizerRuntime,
            analyzer = equalizerAnalyzer,
            captureAnalyzer = handleAudioFocus,
        )
        val peakGuard = FloatPeakGuard {
            externalAudioOutputCoordinator.snapshot.value.appSettings.externalAudio.floatLossyDecoding
        }

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DspAudioSink(
                delegate = DefaultAudioSink.Builder(context)
                    // Float output keeps 24/32-bit PCM intact; without it DefaultAudioSink narrows
                    // every stream to 16 bits before it reaches AudioTrack or the USB DAC.
                    .setEnableFloatOutput(true)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioOutputProvider(
                        InamiAudioOutputProvider(
                            context = context,
                            coordinator = externalAudioOutputCoordinator,
                            externalAudioManager = externalAudioManager,
                            systemVolume = usbSystemVolume,
                            androidUsbDriver = androidUsbDriver,
                            allowDirectOutput = handleAudioFocus,
                            isDspTransparent = {
                                gainProcessor.isTransparent &&
                                    volumeNormalizer.isTransparent &&
                                    equalizerProcessor.isTransparent &&
                                    peakGuard.isTransparent
                            },
                        ),
                    )
                    .build(),
                // Order: ReplayGain/preamp, normalization, user equalizer and its limiter, then the float peak guard.
                processors = listOf(gainProcessor, volumeNormalizer, equalizerProcessor, peakGuard),
                ratePolicy = mixerRatePolicy(reportPath = handleAudioFocus),
                routeSignature = externalAudioOutputCoordinator::routeSignature,
                reporter = if (handleAudioFocus) {
                    pipelineReporter(gainProcessor, volumeNormalizer, equalizerProcessor, peakGuard)
                } else {
                    null
                },
            )

            override fun buildAudioRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                audioSink: AudioSink,
                eventHandler: Handler,
                eventListener: AudioRendererEventListener,
                out: ArrayList<Renderer>,
            ) {
                super.buildAudioRenderers(
                    context,
                    extensionRendererMode,
                    mediaCodecSelector,
                    enableDecoderFallback,
                    audioSink,
                    eventHandler,
                    eventListener,
                    out,
                )
                // Dolby Atmos / DTS go to the device's licensed decoders before FFmpeg can claim them.
                out.add(
                    0,
                    ImmersiveAudioRenderer(
                        context,
                        mediaCodecSelector,
                        enableDecoderFallback,
                        eventHandler,
                        eventListener,
                        audioSink,
                        preferDeviceDecoder = { format ->
                            val external = externalAudioOutputCoordinator.snapshot.value.appSettings.externalAudio
                            val softwareDecoder = if (externalAudioOutputCoordinator.directOutputExpected()) {
                                external.softwareDecoder
                            } else {
                                external.phoneSoftwareDecoder
                            }
                            val floatLossy = external.floatLossyDecoding &&
                                format.sampleMimeType in ImmersiveAudioRenderer.FLOAT_LOSSY_MIME_TYPES
                            !softwareDecoder && !floatLossy
                        },
                    ),
                )
                out.add(
                    DsdAudioRenderer(
                        eventHandler,
                        eventListener,
                        audioSink,
                        policy = dsdPolicy(allowDop = handleAudioFocus),
                    ),
                )
            }
        }.apply {
            // Fall back to the next decoder only when a vendor codec fails to initialise.
            setEnableDecoderFallback(true)
            // FFmpeg decodes lossless sources at full depth and sidesteps vendor codec post-processing.
            // Whether it is preferred is decided per track by ImmersiveAudioRenderer.
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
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

        val playerLabel = if (handleAudioFocus) "primary" else "crossfade"
        if (handleAudioFocus) exoPlayer.addAnalyticsListener(pipelineMonitor.analyticsListener)
        exoPlayer.addAnalyticsListener(GaplessPlaybackLogger(playerLabel = playerLabel))
        if (PerfDiagnostics.enabled) {
            exoPlayer.addAnalyticsListener(EventLogger("InamiExo-$playerLabel"))
            exoPlayer.addAnalyticsListener(PerfPlaybackListener(playerLabel))
        }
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
