package com.tanos.inami.playback

import android.app.ActivityManager
import android.content.Context
import android.os.Handler
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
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
import com.tanos.inami.playback.audio.PauseFade
import com.tanos.inami.playback.audio.PipelineReporter
import com.tanos.inami.playback.audio.DspAudioSink
import com.tanos.inami.playback.audio.FloatPeakGuard
import com.tanos.inami.playback.audio.ChannelLayoutSink
import com.tanos.inami.playback.audio.ImmersiveAudioRenderer
import com.tanos.inami.playback.audio.LayoutFfmpegAudioRenderer
import com.tanos.inami.playback.audio.LoudnessEnhancerController
import com.tanos.inami.playback.audio.OutputRatePolicy
import com.tanos.inami.playback.audio.SystemAudioEffectsBridge
import com.tanos.inami.playback.audio.GainAudioProcessor
import com.tanos.inami.playback.audio.SoundShapeProcessor
import com.tanos.inami.playback.audio.SoundShapeRuntime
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
import com.tanos.inami.playback.external.RouteLossRecovery
import com.tanos.inami.playback.queue.InamiMediaSourceFactory
import com.tanos.inami.playback.queue.StreamMediaCache
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.log10

private const val PLAYBACK_TAG = "InamiPlayback"

/** What the notification's skip buttons say on them. */
private const val SEEK_STEP_MS = 10_000L

internal data class PlaybackBufferProfile(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val backBufferMs: Int,
)

/**
 * A low-RAM phone cannot hold two players' worth of three-minute buffers, so it gets half. Both players get the same,
 * since the one that fades in goes on playing.
 */
internal fun playbackBufferProfile(lowRam: Boolean): PlaybackBufferProfile = if (lowRam) {
    PlaybackBufferProfile(10_000, 90_000, 500, 1_000, 30_000)
} else {
    PlaybackBufferProfile(10_000, 180_000, 500, 1_000, 60_000)
}

internal fun playbackWakeMode(current: MediaItem?, next: MediaItem?): Int =
    if (current.needsNetwork() || next.needsNetwork()) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL

private fun MediaItem?.needsNetwork(): Boolean {
    if (this == null) return false
    val uri = localConfiguration?.uri ?: return true
    return uri.scheme == "http" || uri.scheme == "https" || uri.scheme == com.tanos.inami.common.MusicServerUris.SCHEME
}

@UnstableApi
class InamiPlayer internal constructor(
    val role: PlayerRole,
    val exoPlayer: ExoPlayer,
    val gainProcessor: GainAudioProcessor,
    val volumeNormalizer: VolumeNormalizationProcessor,
    val equalizerProcessor: ParametricEqualizerAudioProcessor,
    internal val pauseFade: PauseFade,
) {
    internal val loudnessEnhancer = LoudnessEnhancerController().also { it.attach(exoPlayer) }
    internal var systemEffects: SystemAudioEffectsBridge? = null

    internal fun release() {
        loudnessEnhancer.release()
        systemEffects?.release()
        systemEffects = null
        exoPlayer.release()
    }
}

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
    private val soundShape: SoundShapeRuntime,
    private val streamMediaCache: StreamMediaCache,
    private val musicServerHttp: dagger.Lazy<com.tanos.inami.network.servers.MusicServerHttp>,
    private val songTrims: com.tanos.inami.data.SongTrimRepository,
) {
    private val mediaSourceFactory by lazy {
        InamiMediaSourceFactory(context, okHttpClient, streamMediaCache.cache, lazy(musicServerHttp::get), songTrims)
    }

    private fun mixerRatePolicy(role: PlayerRole) = object : OutputRatePolicy {
        private var reportPath: (() -> Unit)? = null

        init {
            role.whenPromoted { reportPath?.invoke() }
        }

        private val settings get() = externalAudioOutputCoordinator.snapshot.value.appSettings.externalAudio

        override val quality get() = settings.phoneResamplerQuality

        override fun targetRateHz(format: Format): Int? {
            // Only streams that really reach the DAC skip rate matching; a fallback to Android still gets it.
            // On Android's USB driver the mixer is first asked to run at the stream's own rate.
            when (val route = externalAudioOutputCoordinator.preview(format.sampleRate, format.channelCount)) {
                is ExternalAudioRouteDecision.Direct, is ExternalAudioRouteDecision.Exclusive -> return null
                is ExternalAudioRouteDecision.Android -> if (route.usbDriver && role.isPrimary) {
                    if (androidUsbDriver.prepare(format.sampleRate, format.channelCount, route.reason)) return null
                } else if (role.isPrimary) {
                    androidUsbDriver.release()
                }
                is ExternalAudioRouteDecision.Stop -> Unit
            }
            if (!settings.matchOutputRate) return null
            outputRouteMonitor.refresh()
            return outputRouteMonitor.path.value.route.mixerRateHz
        }

        override fun onPathChanged(sourceRateHz: Int?, deliveredRateHz: Int?, channelCount: Int?) {
            val report = {
                outputRouteMonitor.reportStream(sourceRateHz, deliveredRateHz, channelCount)
                Log.i(
                    PLAYBACK_TAG,
                    "audioPath source=$sourceRateHz delivered=$deliveredRateHz channels=$channelCount " +
                        "route=${outputRouteMonitor.path.value.route}",
                )
                Unit
            }
            reportPath = report
            if (role.isPrimary) report()
        }
    }

    private fun pipelineReporter(
        role: PlayerRole,
        pipeline: AudioPipelineMonitor.PlayerPipeline,
        gain: GainAudioProcessor,
        normalizer: VolumeNormalizationProcessor,
        equalizer: ParametricEqualizerAudioProcessor,
        shaper: SoundShapeProcessor,
        peakGuard: FloatPeakGuard,
    ) = object : PipelineReporter {
        override val levelsObserved: Boolean get() = role.isPrimary && pipelineMonitor.levelsObserved

        override fun onDecodedFormat(pcmEncoding: Int) = pipeline.onDecodedFormat(pcmEncoding)

        override fun onDsp() = pipeline.onDsp(
            DspStage(
                gainDb = if (gain.isTransparent) 0f else (20 * log10(gain.currentFactor.toDouble())).toFloat(),
                normalization = !normalizer.isTransparent,
                equalizer = !equalizer.isTransparent,
                soundShape = !shaper.isTransparent,
                peakGuard = !peakGuard.isTransparent,
            ),
        )

        override fun onLevels(peaks: FloatArray, rms: FloatArray, channels: Int, clippedSamples: Long) {
            pipelineMonitor.onLevels(peaks, rms, channels, clippedSamples)
            onDsp()
        }
    }

    private fun dsdPolicy(role: PlayerRole) = DsdOutputPolicy { format ->
        val external = externalAudioOutputCoordinator.snapshot.value.appSettings.externalAudio
        val direct = externalAudioOutputCoordinator.directOutputExpected()
        if (role.isPrimary && direct && external.dsdNativeDop &&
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

    private fun applyPlaybackWakeMode(player: ExoPlayer, applied: Int): Int {
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let(player::getMediaItemAt)
        val mode = playbackWakeMode(player.currentMediaItem, next)
        if (mode == applied) return applied
        player.setWakeMode(mode)
        return mode
    }

    fun create(role: PlayerRole): InamiPlayer {
        val pipeline = pipelineMonitor.PlayerPipeline(role::isPrimary)
        role.whenPromoted(pipeline::show)
        val gainProcessor = GainAudioProcessor()
        val volumeNormalizer = VolumeNormalizationProcessor { android.util.Log.d("InamiNormalize", it) }
        val equalizerProcessor = ParametricEqualizerAudioProcessor(
            runtime = equalizerRuntime,
            analyzer = equalizerAnalyzer,
            captureAnalyzer = role::isPrimary,
        )
        val shaper = SoundShapeProcessor { soundShape.shape }
        val peakGuard = FloatPeakGuard {
            externalAudioOutputCoordinator.snapshot.value.appSettings.externalAudio.floatLossyDecoding
        }

        val pauseFade = PauseFade()
        val stretcher = SonicAudioProcessor()
        var sink: DspAudioSink? = null
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DspAudioSink(
                delegate = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true)
                    .setAudioProcessorChain(
                        DefaultAudioSink.DefaultAudioProcessorChain(
                            emptyArray(),
                            SilenceSkippingAudioProcessor(),
                            stretcher,
                        ),
                    )
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioOutputProvider(
                        InamiAudioOutputProvider(
                            context = context,
                            coordinator = externalAudioOutputCoordinator,
                            externalAudioManager = externalAudioManager,
                            systemVolume = usbSystemVolume,
                            androidUsbDriver = androidUsbDriver,
                            allowDirectOutput = role::isPrimary,
                            isDspTransparent = {
                                gainProcessor.isTransparent &&
                                    volumeNormalizer.isTransparent &&
                                    equalizerProcessor.isTransparent &&
                                    shaper.isTransparent &&
                                    peakGuard.isTransparent &&
                                    sink?.isStretching != true
                            },
                        ),
                    )
                    .build(),
                processors = listOf(gainProcessor, volumeNormalizer, equalizerProcessor, shaper, peakGuard),
                ratePolicy = mixerRatePolicy(role),
                routeSignature = externalAudioOutputCoordinator::routeSignature,
                pauseFade = pauseFade,
                stretcher = stretcher,
                reporter = pipelineReporter(
                    role, pipeline, gainProcessor, volumeNormalizer, equalizerProcessor, shaper, peakGuard,
                ),
            ).also { sink = it }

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
                val layoutSink = ChannelLayoutSink(audioSink)
                out.add(0, LayoutFfmpegAudioRenderer(eventHandler, eventListener, layoutSink))
                // Dolby Atmos / DTS go to the device's licensed decoders before FFmpeg can claim them.
                out.add(
                    0,
                    ImmersiveAudioRenderer(
                        context,
                        mediaCodecSelector,
                        enableDecoderFallback,
                        eventHandler,
                        eventListener,
                        layoutSink,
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
                        policy = dsdPolicy(role),
                    ),
                )
            }
        }.apply {
            // Fall back to the next decoder only when a vendor codec fails to initialise.
            setEnableDecoderFallback(true)
            // FFmpeg decodes lossless sources at full depth and sidesteps vendor codec post-processing.
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        }

        val lowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
        val buffer = playbackBufferProfile(lowRam)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                buffer.minBufferMs,
                buffer.maxBufferMs,
                buffer.bufferForPlaybackMs,
                buffer.bufferForPlaybackAfterRebufferMs,
            )
            .setBackBuffer(buffer.backBufferMs, true)
            .build()

        val exoPlayer = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(MusicAudioAttributes, role.isPrimary)
            .setHandleAudioBecomingNoisy(role.isPrimary)
            .setSkipSilenceEnabled(false)
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            // Raised to a network lock by [applyPlaybackWakeMode] only while a streaming item is queued.
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setPauseAtEndOfMediaItems(false) // gapless: never pause between adjacent items
            .build()

        exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)

        val playerLabel = role.label
        exoPlayer.addAnalyticsListener(pipeline)
        exoPlayer.addListener(
            RouteLossRecovery(exoPlayer, role::isPrimary, externalAudioOutputCoordinator::routeSignature),
        )
        var appliedWakeMode = C.WAKE_MODE_LOCAL
        if (PerfDiagnostics.enabled) {
            exoPlayer.addAnalyticsListener(GaplessPlaybackLogger(playerLabel = playerLabel))
            exoPlayer.addAnalyticsListener(EventLogger("InamiExo-$playerLabel"))
            exoPlayer.addAnalyticsListener(PerfPlaybackListener(playerLabel))
        }
        exoPlayer.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                    appliedWakeMode = applyPlaybackWakeMode(exoPlayer, appliedWakeMode)
                }
            }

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

        return InamiPlayer(role, exoPlayer, gainProcessor, volumeNormalizer, equalizerProcessor, pauseFade)
    }
}
