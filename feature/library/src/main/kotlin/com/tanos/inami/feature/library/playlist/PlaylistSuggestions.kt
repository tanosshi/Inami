package com.tanos.inami.feature.library.playlist

import com.tanos.inami.common.userMessage

import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationProviderResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.mergeRecommendationCandidates
import com.tanos.inami.model.playlistRecommendationSeeds
import com.tanos.inami.model.recommendationIdentityKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope

/** The row of suggested songs under a playlist. */
internal class PlaylistSuggestions(
    private val scope: CoroutineScope,
    private val detail: StateFlow<PlaylistDetailState>,
    private val playlistRepository: PlaylistRepository,
    private val recommendationRepository: RecommendationRepository,
    private val autoPlaylistRepository: com.tanos.inami.data.AutoPlaylistRepository,
) {
    private val _state = MutableStateFlow(PlaylistRecommendationsUi())
    val state: StateFlow<PlaylistRecommendationsUi> = _state.asStateFlow()

    /** Null until the stored settings are read, so the row never mistakes the default "streaming off" for the real one. */
    var streamingEnabled: Boolean? = null
    private var loadJob: Job? = null
    private var loadedPlaylistId: Long? = null
    private var round = 0
    private val shownIds = mutableSetOf<String>()

    /**
     * Fills the rail under the songs with online tracks related to the playlist's own artists.
     * Runs once per open: a failure keeps the retry row, and a hidden rail means nothing to show.
     */
    fun load() {
        val playlistId = detail.value.playlistId ?: return
        val shown = detail.value
        if (shown.tracks.isEmpty() && shown.onlineTracks.isEmpty()) {
            if (shown.loaded) reset()
            return
        }
        val streaming = streamingEnabled ?: return
        if (!streaming) {
            reset()
            return
        }
        if (loadedPlaylistId != playlistId) {
            shownIds.clear()
            round = 0
            loadedPlaylistId = playlistId
        } else if (loadJob?.isActive == true || _state.value.status == PlaylistRecommendationStatus.Ready) {
            return
        }
        startLoading()
    }

    private fun startLoading() {
        loadJob?.cancel()
        _state.value = PlaylistRecommendationsUi(status = PlaylistRecommendationStatus.Loading)
        val shown = detail.value
        val fresh = round > 0
        loadJob = scope.launch {
            if (autoPlaylistRepository.kindFor(shown.playlistId ?: return@launch)?.isNegative == true) {
                _state.value = PlaylistRecommendationsUi()
                return@launch
            }
            val loadStartedAt = android.os.SystemClock.elapsedRealtime()
            val seeds = playlistRecommendationSeeds(
                tracks = shown.tracks,
                onlineTracks = shown.onlineTracks,
                limit = SEEDS_PER_ROUND,
                offset = round * SEEDS_PER_ROUND,
            )
            if (seeds.isEmpty()) {
                _state.value = PlaylistRecommendationsUi()
                return@launch
            }
            val excludedKeys = buildSet {
                shown.tracks.forEach { add(recommendationIdentityKey(it.artist, it.title)) }
                shown.onlineTracks.forEach { add(recommendationIdentityKey(it.artist, it.title)) }
                seeds.forEach { add(recommendationIdentityKey(it.artist, it.title)) }
            }
            val excludedIds = buildSet {
                shown.onlineTracks.forEach { add(it.sourceId) }
                addAll(shownIds)
            }
            coroutineScope {
                val answers = Channel<Pair<Boolean, List<RecommendationCandidate>>>(Channel.UNLIMITED)
                seeds.forEach { seed ->
                    launch {
                        val result = recommendationRepository.relatedTracks(
                            seed = seed,
                            limit = SONGS_PER_SEED,
                            excludeIds = excludedIds,
                            fresh = fresh,
                        )
                        val success = result is RecommendationProviderResult.Success
                        val candidates = (result as? RecommendationProviderResult.Success)?.page?.candidates
                        answers.send(success to candidates.orEmpty())
                    }
                }
                val batches = ArrayList<List<RecommendationCandidate>>(seeds.size)
                var answered = 0
                repeat(seeds.size) {
                    val (success, candidates) = answers.receive()
                    answered++
                    val firstAnswer = _state.value.items.isEmpty()
                    if (success && candidates.isNotEmpty()) batches += candidates
                    publish(
                        batches = batches,
                        excludedKeys = excludedKeys,
                        excludedIds = excludedIds,
                        finished = answered == seeds.size,
                    )
                    if (firstAnswer && _state.value.items.isNotEmpty()) {
                        android.util.Log.d(
                            "InamiRail",
                            "first cards in ${android.os.SystemClock.elapsedRealtime() - loadStartedAt}ms",
                        )
                    }
                }
            }
        }
    }

    /** Merges whatever has answered so far; a song added mid-load never becomes a card. */
    private fun publish(
        batches: List<List<RecommendationCandidate>>,
        excludedKeys: Set<String>,
        excludedIds: Set<String>,
        finished: Boolean,
    ) {
        val presentIds = detail.value.onlineTracks.mapTo(hashSetOf()) { it.sourceId }
        val items = mergeRecommendationCandidates(
            batches, excludedKeys, excludedIds + presentIds, limit = MAX_PLAYLIST_RECOMMENDATIONS,
        )
            .map { it.toRemoteTrack() }
        shownIds += items.mapTo(hashSetOf()) { it.sourceId }
        val status = when {
            items.isNotEmpty() -> PlaylistRecommendationStatus.Ready
            !finished -> PlaylistRecommendationStatus.Loading
            batches.isEmpty() -> PlaylistRecommendationStatus.Failed
            else -> PlaylistRecommendationStatus.Hidden
        }
        _state.value = PlaylistRecommendationsUi(status = status, items = items)
    }

    fun add(track: RemoteTrack) {
        val playlistId = detail.value.playlistId ?: return
        if (_state.value.status != PlaylistRecommendationStatus.Ready) return
        if (track.sourceId in _state.value.addedIds) return
        _state.update { it.copy(addedIds = it.addedIds + track.sourceId, message = null) }
        scope.launch {
            val added = runCatching { playlistRepository.addResolvedOnlineTracks(playlistId, listOf(track)) }
            if (added.isFailure) {
                _state.update {
                    it.copy(
                        addedIds = it.addedIds - track.sourceId,
                        message = added.exceptionOrNull()?.userMessage ?: "Couldn’t add that song.",
                    )
                }
                return@launch
            }
            delay(ADD_FEEDBACK_MS)
            if (detail.value.playlistId != playlistId) return@launch
            _state.update { state ->
                val remaining = state.items.filterNot { item -> item.sourceId == track.sourceId }
                state.copy(
                    status = if (remaining.isEmpty()) {
                        PlaylistRecommendationStatus.Hidden
                    } else {
                        PlaylistRecommendationStatus.Ready
                    },
                    items = remaining,
                    addedIds = state.addedIds - track.sourceId,
                )
            }
        }
    }

    fun refresh() {
        loadedPlaylistId = detail.value.playlistId ?: return
        round++
        startLoading()
    }

    /** A rail song added from anywhere, including the player's plus, leaves the rail instead of lingering on it. */
    fun removeAdded(onlineTracks: List<RemoteTrack>) {
        val state = _state.value
        if (state.items.isEmpty()) return
        val presentIds = onlineTracks.mapTo(hashSetOf()) { it.sourceId }
        val remaining = state.items.filterNot { it.sourceId in presentIds }
        if (remaining.size == state.items.size) return
        _state.update {
            it.copy(
                status = if (remaining.isEmpty()) PlaylistRecommendationStatus.Hidden else it.status,
                items = remaining,
                addedIds = it.addedIds - presentIds,
            )
        }
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }

    fun reset() {
        loadJob?.cancel()
        loadJob = null
        loadedPlaylistId = null
        round = 0
        shownIds.clear()
        _state.value = PlaylistRecommendationsUi()
    }

    private fun RecommendationCandidate.toRemoteTrack(): RemoteTrack = RemoteTrack(
        sourceId = remoteId,
        sourceUrl = sourceUrl ?: "https://www.youtube.com/watch?v=$remoteId",
        title = title,
        artist = artists.filter { it.isNotBlank() }.joinToString(", ").ifBlank { null },
        album = album,
        durationMs = durationMs ?: 0L,
        thumbnailUrl = artworkUrl,
        backend = StreamSource.NEWPIPE,
        youtubeInfo = com.tanos.inami.model.YouTubeMusicResultInfo(
            resultType = "song".takeIf { contentType == com.tanos.inami.model.RecommendationContentType.SONG },
            videoId = remoteId,
        ),
    )

    private companion object {
        const val SONGS_PER_SEED = 20
        const val SEEDS_PER_ROUND = 2
        const val ADD_FEEDBACK_MS = 650L
    }
}
