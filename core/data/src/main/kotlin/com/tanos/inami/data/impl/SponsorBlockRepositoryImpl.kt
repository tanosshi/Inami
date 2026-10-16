package com.tanos.inami.data.impl

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SponsorBlockRepository
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SponsorCategory
import com.tanos.inami.model.SponsorTimeline
import com.tanos.inami.network.SponsorBlockClient
import com.tanos.inami.network.youtubeVideoIdOf
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Singleton
class SponsorBlockRepositoryImpl @Inject internal constructor(
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
    private val client: SponsorBlockClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SponsorBlockRepository {
    private val _timeline = MutableStateFlow(SponsorTimeline.Empty)
    override val timeline: StateFlow<SponsorTimeline> = _timeline.asStateFlow()
    private val _alignsLyrics = MutableStateFlow(true)
    override val alignsLyrics: StateFlow<Boolean> = _alignsLyrics.asStateFlow()
    private val _skips = MutableSharedFlow<SponsorCategory>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val skips: Flow<SponsorCategory> = _skips.asSharedFlow()

    private val cache = Collections.synchronizedMap(object : LinkedHashMap<String, SponsorTimeline>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SponsorTimeline>) = size > CACHE_SIZE
    })

    fun attach(scope: CoroutineScope) {
        scope.launch(ioDispatcher) {
            settingsRepository.observeSettings().map { it.sponsorBlock.alignLyrics }.distinctUntilChanged()
                .collect { _alignsLyrics.value = it }
        }
        scope.launch(ioDispatcher) {
            combine(
                playerController.state.map { state ->
                    state.currentSong
                        ?.takeIf { it.source == SongSource.STREAM }
                        ?.let { song -> (song.streamSourceUrl ?: song.sourceUri).let(::youtubeVideoIdOf) }
                }.distinctUntilChanged(),
                settingsRepository.observeSettings().map { it.sponsorBlock }.distinctUntilChanged(),
            ) { videoId, settings -> videoId?.takeIf { settings.enabled } to settings.categories }
                .distinctUntilChanged()
                .collectLatest { (videoId, categories) ->
                    _timeline.value = SponsorTimeline.Empty
                    if (videoId == null || categories.isEmpty()) return@collectLatest
                    val key = "$videoId|${categories.sorted().joinToString(",")}"
                    val loaded = cache[key] ?: try {
                        SponsorTimeline(videoId, client.segments(videoId, categories)).also { cache[key] = it }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w(TAG, "SponsorBlock lookup failed for $videoId", error)
                        return@collectLatest
                    }
                    _timeline.value = loaded
                    if (loaded.segments.isEmpty()) return@collectLatest
                    // Each segment is skipped once. A stream seek can land on a keyframe just before the target,
                    // still inside the segment; skipping again would pin playback there. Going back before a
                    // segment re-arms it, and seeking into one on purpose plays it.
                    val skipped = HashSet<Long>()
                    var lastPositionMs = -1L
                    playerController.positionState.collect { position ->
                        val now = position.positionMs
                        if (lastPositionMs >= 0 && now + BACKWARD_JUMP_MS < lastPositionMs) {
                            skipped.removeAll { start -> start + REARM_MARGIN_MS >= now }
                        }
                        lastPositionMs = now
                        val segment = loaded.segments.firstOrNull { now >= it.startMs && now < it.endMs - END_SLACK_MS }
                            ?: return@collect
                        if (!skipped.add(segment.startMs)) return@collect
                        playerController.seekTo(segment.endMs)
                        _skips.tryEmit(segment.category)
                    }
                }
        }
    }

    private companion object {
        const val TAG = "SponsorBlock"
        const val CACHE_SIZE = 64
        const val END_SLACK_MS = 400L
        const val REARM_MARGIN_MS = 500L
        const val BACKWARD_JUMP_MS = 2_000L
    }
}
