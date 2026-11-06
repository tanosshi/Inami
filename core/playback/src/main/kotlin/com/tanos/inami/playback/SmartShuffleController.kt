package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import com.tanos.inami.data.SmartShuffleExtendRequest
import com.tanos.inami.data.SmartShuffleHistoryItem
import com.tanos.inami.data.SmartShuffleLoudness
import com.tanos.inami.data.SmartShufflePlanRequest
import com.tanos.inami.data.SmartShuffleQueueItem
import com.tanos.inami.data.SmartShuffleReason
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.data.SmartShuffleScope
import com.tanos.inami.data.SmartShuffleSourceType
import com.tanos.inami.data.SmartShuffleTransitionEvent
import com.tanos.inami.data.SmartShuffleTransitionType
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.analysis.LoudnessProbe
import com.tanos.inami.playback.queue.MediaItemMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

@UnstableApi
internal class SmartShuffleController(
    private val player: ExoPlayer,
    private val repository: SmartShuffleRepository,
    private val scope: CoroutineScope,
    private val defaultDispatcher: CoroutineDispatcher,
    private val now: () -> Long = System::currentTimeMillis,
    private val nextSeed: () -> Long = { Random.nextLong() },
    private val loudnessProbe: LoudnessProbe? = null,
    private val pickSchedule: OnlinePickSchedule? = null,
) {
    private var scheduleJob: Job? = null
    private var enabled = false
    private var queueGeneration = 0L
    private var sessionSeed = nextSeed()
    private var planningJob: Job? = null
    private var probeJob: Job? = null
    private var probeReplans = 0
    private var snapshotMediaIds = emptyList<String>()
    private var snapshot = emptyList<SmartShuffleQueueSnapshot>()
        set(value) {
            field = value
            snapshotMediaIds = value.map(SmartShuffleQueueSnapshot::mediaId)
        }
    private val playedStableIds = mutableListOf<String>()
    private val pinnedStableIds = linkedSetOf<String>()
    private val recentHistory = ArrayDeque<SmartShuffleHistoryItem>()
    private var currentStableId: String? = null
    private var currentOrder: IntArray? = null
    private var smartPrefixEndExclusive = 0
    private var departurePositionMs = 0L
    private var applyingOrder = false

    private val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            reconcileQueue()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (applyingOrder) return
            if (shuffleModeEnabled) requestPlan(force = true) else cancelPlan()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            handleTransition(mediaItem, reason)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            departurePositionMs = oldPosition.positionMs
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (repeatMode == Player.REPEAT_MODE_ONE) cancelPlan()
            else if (player.shuffleModeEnabled && enabled) requestPlan(force = true)
        }
    }

    fun start() {
        snapshot = SmartShuffleQueuePolicy.snapshots(mediaIds())
        currentStableId = snapshot.getOrNull(player.currentMediaItemIndex)?.stableId
        restorePlayerTraversal()
        player.addListener(listener)
        if (player.shuffleModeEnabled) requestPlan(force = true)
        scheduleJob = pickSchedule?.let { schedule ->
            scope.launch { schedule.anchorsByPick.collect { applyScheduleToCurrentOrder() } }
        }
    }

    /** A pick scheduled after the order was applied moves into place without waiting for the next plan. */
    private fun applyScheduleToCurrentOrder() {
        val order = currentOrder ?: return
        if (applyingOrder || !enabled || !player.shuffleModeEnabled) return
        val scheduled = scheduled(order)
        if (scheduled.contentEquals(order)) return
        applyingOrder = true
        try {
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(scheduled.copyOf(), sessionSeed))
            currentOrder = scheduled
        } finally {
            applyingOrder = false
        }
    }

    private fun applyScheduledTraversal() {
        val order = playerTraversalOrder()
        if (!SmartShuffleQueuePolicy.isPermutation(order, player.mediaItemCount)) return
        val scheduled = scheduled(order)
        if (scheduled.contentEquals(order)) return
        applyingOrder = true
        try {
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(scheduled.copyOf(), sessionSeed))
            currentOrder = scheduled
        } finally {
            applyingOrder = false
        }
    }

    private fun scheduled(order: IntArray): IntArray {
        val anchors = pickSchedule?.anchorsByPick?.value.orEmpty()
        if (anchors.isEmpty()) return order
        return SmartShuffleQueuePolicy.withScheduledPicks(order, player.currentMediaItemIndex, mediaIds(), anchors)
    }

    private fun restorePlayerTraversal() {
        if (!player.shuffleModeEnabled || snapshot.isEmpty()) return
        val order = playerTraversalOrder()
        if (!SmartShuffleQueuePolicy.isPermutation(order, snapshot.size)) return
        currentOrder = order
        playedStableIds.clear()
        playedStableIds += SmartShuffleQueuePolicy.restoredPlayedStableIds(
            snapshot = snapshot,
            traversalOrder = order,
            currentQueueIndex = player.currentMediaItemIndex,
        )
        smartPrefixEndExclusive = order.size
        sessionSeed = SmartShuffleQueuePolicy.restoredSessionSeed(snapshot, order)
    }

    private fun playerTraversalOrder(): IntArray {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return IntArray(0)
        val count = timeline.windowCount
        val order = IntArray(count)
        var size = 0
        var index = timeline.getFirstWindowIndex(true)
        while (index != C.INDEX_UNSET && size < count) {
            order[size++] = index
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
        }
        return if (size == count) order else order.copyOf(size)
    }

    fun release() {
        cancelPlan()
        cancelProbe()
        scheduleJob?.cancel()
        scheduleJob = null
        player.removeListener(listener)
    }

    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        if (!player.shuffleModeEnabled || player.mediaItemCount < 2) return
        if (value) requestPlan(force = true) else applyOrdinaryShuffle()
    }

    private fun reconcileQueue() {
        // Every applied plan changes the timeline too; compare plain ids before building stable ids for each item.
        val ids = mediaIds()
        if (ids == snapshotMediaIds) {
            restoreDriftedOrder()
            return
        }
        val old = snapshot
        val updated = SmartShuffleQueuePolicy.snapshots(ids)

        val oldCurrent = currentStableId
        val newCurrent = updated.getOrNull(player.currentMediaItemIndex)?.stableId
        val mutation = SmartShuffleQueuePolicy.detectMutation(old, updated, oldCurrent)
        when {
            updated.isEmpty() -> resetSession(updated, null)
            old.isEmpty() || mutation.replacedQueue -> resetSession(updated, newCurrent)
            else -> {
                mutation.removedStableIds.forEach { removed ->
                    playedStableIds.removeAll { it == removed }
                    pinnedStableIds.remove(removed)
                    recentHistory.removeAll { it.stableQueueId == removed }
                }
                mutation.playNextStableIds.forEach(pinnedStableIds::add)
                mutation.movedStableId?.let(pinnedStableIds::add)
                snapshot = updated
                currentStableId = newCurrent
                queueGeneration++
                cancelPlan()
                if (
                    player.shuffleModeEnabled &&
                    (mutation.playNextStableIds.isNotEmpty() || mutation.movedStableId != null)
                ) {
                    applyPinnedOrderImmediately()
                }
                // An online pick lands at a random slot until the next plan; put it behind its anchor right away.
                val anchors = pickSchedule?.anchorsByPick?.value.orEmpty()
                val oldIds = old.mapTo(HashSet(), SmartShuffleQueueSnapshot::stableId)
                if (
                    player.shuffleModeEnabled && enabled &&
                    updated.any { it.mediaId in anchors && it.stableId !in oldIds }
                ) {
                    applyScheduledTraversal()
                }
            }
        }
        if (player.shuffleModeEnabled && enabled && player.repeatMode != Player.REPEAT_MODE_ONE) {
            requestPlan(force = true)
        }
    }

    private fun resetSession(updated: List<SmartShuffleQueueSnapshot>, newCurrent: String?) {
        cancelPlan()
        snapshot = updated
        currentStableId = newCurrent
        playedStableIds.clear()
        pinnedStableIds.clear()
        currentOrder = null
        smartPrefixEndExclusive = 0
        sessionSeed = nextSeed()
        queueGeneration++
        probeReplans = 0
        cancelProbe()
    }

    private fun handleTransition(mediaItem: MediaItem?, reason: Int) {
        val previousId = currentStableId
        val nextId = snapshot.getOrNull(player.currentMediaItemIndex)?.stableId
        if (previousId != null && nextId != null && previousId != nextId) {
            updateTraversal(previousId, nextId)
            recordHistory(previousId)
            recordTransition(previousId, nextId, reason)
            pinnedStableIds.remove(nextId)
            probeReplans = 0
        }
        currentStableId = nextId

        if (
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT &&
            player.repeatMode == Player.REPEAT_MODE_ALL
        ) {
            playedStableIds.clear()
            sessionSeed = nextSeed()
            queueGeneration++
            requestPlan(force = true)
            return
        }
        if (!enabled || !player.shuffleModeEnabled || player.repeatMode == Player.REPEAT_MODE_ONE) return
        val order = currentOrder ?: return requestPlan(force = false)
        val currentOrderPosition = order.indexOf(player.currentMediaItemIndex)
        if (currentOrderPosition < 0 || smartPrefixEndExclusive - currentOrderPosition <= LOW_WATER_MARK) {
            requestPlan(force = false, extend = true)
        }
    }

    private fun updateTraversal(previousId: String, nextId: String) {
        val priorPosition = playedStableIds.indexOf(nextId)
        if (priorPosition >= 0) {
            while (playedStableIds.size > priorPosition) playedStableIds.removeLast()
        } else {
            playedStableIds.remove(previousId)
            playedStableIds.add(previousId)
        }
    }

    private fun recordHistory(stableId: String) {
        val item = snapshot.firstOrNull { it.stableId == stableId } ?: return
        val mediaItem = player.getMediaItemAt(item.queueIndex)
        recentHistory.addLast(
            SmartShuffleHistoryItem(
                localSongId = localSongId(mediaItem),
                stableQueueId = stableId,
                primaryArtist = mediaItem.mediaMetadata.artist?.toString(),
                album = mediaItem.mediaMetadata.albumTitle?.toString(),
                emittedAtEpochMs = now(),
            ),
        )
        while (recentHistory.size > MAX_HISTORY_SIZE) recentHistory.removeFirst()
    }

    private fun recordTransition(fromStableId: String, toStableId: String, reason: Int) {
        val from = snapshot.firstOrNull { it.stableId == fromStableId } ?: return
        val to = snapshot.firstOrNull { it.stableId == toStableId } ?: return
        val fromId = localSongId(player.getMediaItemAt(from.queueIndex)) ?: return
        val toId = localSongId(player.getMediaItemAt(to.queueIndex)) ?: return
        val type = when {
            pinnedStableIds.contains(toStableId) -> SmartShuffleTransitionType.MANUAL_QUEUE
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> SmartShuffleTransitionType.COMPLETED
            departurePositionMs < EARLY_SKIP_THRESHOLD_MS -> SmartShuffleTransitionType.EARLY_SKIP
            else -> SmartShuffleTransitionType.COMPLETED
        }
        scope.launch {
            repository.recordTransition(
                SmartShuffleTransitionEvent(fromId, toId, type, now()),
            )
        }
    }

    private fun requestPlan(force: Boolean, extend: Boolean = false) {
        if (!enabled || !player.shuffleModeEnabled || player.repeatMode == Player.REPEAT_MODE_ONE) return
        if (player.mediaItemCount < 2 || player.currentMediaItemIndex !in 0 until player.mediaItemCount) return
        if (!force && planningJob?.isActive == true) return

        val request = buildRequest() ?: return
        val expectedCurrentId = currentStableId
        val previousOrder = currentOrder
        val startedAtNs = System.nanoTime()
        planningJob?.cancel()
        planningJob = scope.launch {
            try {
                val result = withContext(defaultDispatcher) {
                    if (extend && previousOrder != null) {
                        repository.extendPlan(
                            SmartShuffleExtendRequest(request, previousOrder, smartPrefixEndExclusive),
                        ).let {
                            PlanResult(
                                it.orderedQueueIndices,
                                it.smartPrefixLength,
                                request.seed,
                                it.reasonsByQueueIndex,
                            )
                        }
                    } else {
                        repository.createPlan(request)
                            .let {
                                PlanResult(
                                    it.orderedQueueIndices,
                                    it.smartPrefixLength,
                                    it.randomSeed,
                                    it.reasonsByQueueIndex,
                                )
                            }
                    }
                }
                if (!isCurrent(request, expectedCurrentId, result.order)) return@launch
                val currentPosition = result.order.indexOf(request.currentQueueIndex)
                val reasons = result.reasonsByQueueIndex.values.map { it.name }.toSet()
                SmartShuffleDiagnostics.recordPlan(
                    SmartShufflePlanDiagnostic(
                        queueGeneration = request.queueGeneration,
                        scope = request.scope.name,
                        queueSize = request.queue.size,
                        candidateCount = request.queue.count { it.isPlayable && !it.isUnavailable },
                        availableSignals = reasons,
                        planningTimeMs = (System.nanoTime() - startedAtNs) / 1_000_000L,
                        selectedQueueIndex = result.order.getOrNull(currentPosition + 1),
                        selectionReasons = reasons,
                        replanReason = when {
                            extend -> "LOW_WATER"
                            force -> "INVALIDATED"
                            else -> "INITIAL"
                        },
                    ),
                )
                applyOrder(result)
                probeUpcoming(result.order)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: IllegalArgumentException) {
                applyOrdinaryShuffle()
            }
        }
    }

    private fun buildRequest(): SmartShufflePlanRequest? {
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex !in snapshot.indices) return null
        val items = snapshot.map { snapshotItem ->
            val item = player.getMediaItemAt(snapshotItem.queueIndex)
            val metadata = item.mediaMetadata
            val source = MediaItemMapper.sourceOf(item)
            SmartShuffleQueueItem(
                queueIndex = snapshotItem.queueIndex,
                stableQueueId = snapshotItem.stableId,
                localSongId = localSongId(item),
                sourceType = if (source == SongSource.LOCAL) SmartShuffleSourceType.LOCAL else SmartShuffleSourceType.REMOTE,
                title = metadata.title?.toString().orEmpty(),
                artists = metadata.artist?.toString()?.let { ArtistCredit.splitOn(it, ARTIST_SEPARATORS) }.orEmpty(),
                albumArtist = metadata.albumArtist?.toString(),
                album = metadata.albumTitle?.toString(),
                genres = metadata.genre?.toString()?.takeIf(String::isNotBlank)?.let(::setOf).orEmpty(),
                year = metadata.recordingYear,
                durationMs = null,
                folderKey = null,
                isPlayable = metadata.isPlayable != false,
                isUnavailable = false,
                wasManuallyPinned = snapshotItem.stableId in pinnedStableIds,
                loudnessLufs = loudnessOf(item),
            )
        }
        val indexByStableId = snapshot.associate { it.stableId to it.queueIndex }
        return SmartShufflePlanRequest(
            queue = items,
            currentQueueIndex = currentIndex,
            playedQueueIndices = playedStableIds.mapNotNull(indexByStableId::get).distinct(),
            pinnedNextIndices = pinnedStableIds.mapNotNull(indexByStableId::get).distinct(),
            scope = if (items.any { it.sourceType == SmartShuffleSourceType.REMOTE }) {
                SmartShuffleScope.MIXED_QUEUE
            } else {
                SmartShuffleScope.LIBRARY
            },
            recentHistory = recentHistory.toList(),
            queueGeneration = queueGeneration,
            stableQueueId = SmartShuffleQueuePolicy.stableQueueId(snapshot),
            seed = sessionSeed,
        )
    }

    private fun isCurrent(
        request: SmartShufflePlanRequest,
        expectedCurrentId: String?,
        order: IntArray,
    ): Boolean =
        enabled &&
            player.shuffleModeEnabled &&
            request.queueGeneration == queueGeneration &&
            request.stableQueueId == SmartShuffleQueuePolicy.stableQueueId(snapshot) &&
            request.queue.size == player.mediaItemCount &&
            expectedCurrentId == currentStableId &&
            SmartShuffleQueuePolicy.isPermutation(order, player.mediaItemCount)

    private fun applyOrder(result: PlanResult) {
        applyingOrder = true
        try {
            val order = scheduled(result.order)
            // A new shuffle order is a timeline change: every controller gets the whole queue again.
            if (!playerTraversalOrder().contentEquals(order)) {
                player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, result.seed))
            }
            currentOrder = order.copyOf()
            val prefixStart = result.order.indexOf(player.currentMediaItemIndex).coerceAtLeast(0)
            smartPrefixEndExclusive = (prefixStart + 1 + result.smartPrefixLength)
                .coerceAtMost(result.order.size)
        } finally {
            applyingOrder = false
        }
    }

    private fun applyPinnedOrderImmediately() {
        val indexByStableId = snapshot.associate { it.stableId to it.queueIndex }
        val order = scheduled(
            SmartShuffleQueuePolicy.pinnedOrder(
                size = player.mediaItemCount,
                playedIndices = playedStableIds.mapNotNull(indexByStableId::get),
                currentIndex = player.currentMediaItemIndex,
                pinnedIndices = pinnedStableIds.mapNotNull(indexByStableId::get),
            ),
        )
        applyingOrder = true
        try {
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, sessionSeed))
            currentOrder = order
        } finally {
            applyingOrder = false
        }
    }

    private fun applyOrdinaryShuffle() {
        if (!player.shuffleModeEnabled || player.mediaItemCount < 2) return
        cancelPlan()
        val indexByStableId = snapshot.associate { it.stableId to it.queueIndex }
        val seed = nextSeed()
        val order = scheduled(
            SmartShuffleQueuePolicy.randomOrder(
                size = player.mediaItemCount,
                playedIndices = playedStableIds.mapNotNull(indexByStableId::get),
                currentIndex = player.currentMediaItemIndex,
                pinnedIndices = pinnedStableIds.mapNotNull(indexByStableId::get),
                seed = seed,
            ),
        )
        applyingOrder = true
        try {
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, seed))
            currentOrder = null
            smartPrefixEndExclusive = 0
        } finally {
            applyingOrder = false
        }
    }

    private fun cancelPlan() {
        planningJob?.cancel()
        planningJob = null
    }

    /**
     * Replacing a media item with a new uri (an online song getting its stream) makes ExoPlayer remove
     * and re-insert it, and the shuffle order drops the item at a random slot. The queue itself is
     * unchanged, so put the planned order back.
     */
    private fun restoreDriftedOrder() {
        val order = currentOrder ?: return
        if (applyingOrder || !enabled || !player.shuffleModeEnabled) return
        if (!SmartShuffleQueuePolicy.isPermutation(order, player.mediaItemCount)) return
        if (playerTraversalOrder().contentEquals(order)) return
        applyingOrder = true
        try {
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.copyOf(), sessionSeed))
        } finally {
            applyingOrder = false
        }
    }

    private fun loudnessOf(item: MediaItem): Double? {
        val extras = item.mediaMetadata.extras
        if (extras != null && extras.containsKey(MediaItemMapper.EXTRA_TRACK_GAIN_DB)) {
            return SmartShuffleLoudness.fromReplayGain(extras.getFloat(MediaItemMapper.EXTRA_TRACK_GAIN_DB).toDouble())
        }
        val songId = localSongId(item) ?: return null
        val uri = item.localConfiguration?.uri ?: return null
        return loudnessProbe?.cached(songId, uri)
    }

    /**
     * Measures the next few songs that have no loudness yet, then replans once with what was
     * learned so a quiet song doesn't follow a loud one just because nothing was known about it.
     */
    private fun probeUpcoming(order: IntArray) {
        val probe = loudnessProbe ?: return
        if (probeReplans >= MAX_PROBE_REPLANS || probeJob?.isActive == true) return
        val start = order.indexOf(player.currentMediaItemIndex)
        if (start < 0) return
        val targets = (start until minOf(order.size, start + 1 + PROBE_AHEAD)).mapNotNull { position ->
            val item = player.getMediaItemAt(order[position])
            val songId = localSongId(item) ?: return@mapNotNull null
            val uri = item.localConfiguration?.uri ?: return@mapNotNull null
            if (loudnessOf(item) != null) null else LoudnessProbe.Target(songId, uri)
        }
        if (targets.isEmpty()) return
        val generation = queueGeneration
        probeJob = scope.launch {
            val learned = probe.measure(targets)
            if (learned && generation == queueGeneration && probeReplans < MAX_PROBE_REPLANS) {
                probeReplans++
                requestPlan(force = true)
            }
        }
    }

    private fun cancelProbe() {
        probeJob?.cancel()
        probeJob = null
    }

    private fun mediaIds(): List<String> =
        List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }

    private fun localSongId(item: MediaItem): Long? =
        item.mediaId.toLongOrNull().takeIf { MediaItemMapper.sourceOf(item) == SongSource.LOCAL }

    private data class PlanResult(
        val order: IntArray,
        val smartPrefixLength: Int,
        val seed: Long,
        val reasonsByQueueIndex: Map<Int, SmartShuffleReason>,
    )

    private companion object {
        const val LOW_WATER_MARK = 15
        const val MAX_HISTORY_SIZE = 100
        const val EARLY_SKIP_THRESHOLD_MS = 30_000L
        const val PROBE_AHEAD = 6
        const val MAX_PROBE_REPLANS = 2
        val ARTIST_SEPARATORS = Regex("[,;&/]")
    }
}

internal data class SmartShuffleQueueSnapshot(
    val queueIndex: Int,
    val mediaId: String,
    val stableId: String,
)

internal data class SmartShuffleQueueMutation(
    val replacedQueue: Boolean,
    val removedStableIds: Set<String>,
    val playNextStableIds: List<String>,
    val movedStableId: String?,
)

internal object SmartShuffleQueuePolicy {
    fun snapshots(mediaIds: List<String>): List<SmartShuffleQueueSnapshot> {
        val occurrences = mutableMapOf<String, Int>()
        return mediaIds.mapIndexed { index, mediaId ->
            val occurrence = occurrences.getOrDefault(mediaId, 0)
            occurrences[mediaId] = occurrence + 1
            SmartShuffleQueueSnapshot(index, mediaId, "$mediaId#$occurrence")
        }
    }

    fun detectMutation(
        old: List<SmartShuffleQueueSnapshot>,
        updated: List<SmartShuffleQueueSnapshot>,
        currentStableId: String?,
    ): SmartShuffleQueueMutation {
        val oldIds = old.map(SmartShuffleQueueSnapshot::stableId)
        val newIds = updated.map(SmartShuffleQueueSnapshot::stableId)
        val overlap = oldIds.toSet().intersect(newIds.toSet())
        val replaced = oldIds.isNotEmpty() && updated.isNotEmpty() &&
            (overlap.isEmpty() || (currentStableId !in newIds && overlap.size * 2 < minOf(oldIds.size, newIds.size)))
        val removed = oldIds.toSet() - newIds.toSet()
        val added = newIds.toSet() - oldIds.toSet()
        val currentIndex = newIds.indexOf(currentStableId)
        val playNext = if (currentIndex >= 0) {
            newIds.drop(currentIndex + 1).takeWhile(added::contains)
        } else {
            emptyList()
        }
        val moved = if (added.isEmpty() && removed.isEmpty() && oldIds != newIds) {
            detectSingleMove(oldIds, newIds)
        } else {
            null
        }
        return SmartShuffleQueueMutation(replaced, removed, playNext, moved)
    }

    fun pinnedOrder(
        size: Int,
        playedIndices: List<Int>,
        currentIndex: Int,
        pinnedIndices: List<Int>,
    ): IntArray = prefixOrder(size, playedIndices, currentIndex, pinnedIndices) { it }

    fun randomOrder(
        size: Int,
        playedIndices: List<Int>,
        currentIndex: Int,
        pinnedIndices: List<Int>,
        seed: Long,
    ): IntArray = prefixOrder(size, playedIndices, currentIndex, pinnedIndices) {
        it.shuffled(Random(seed))
    }

    private fun prefixOrder(
        size: Int,
        playedIndices: List<Int>,
        currentIndex: Int,
        pinnedIndices: List<Int>,
        orderRemaining: (List<Int>) -> List<Int>,
    ): IntArray {
        val fixed = (playedIndices + currentIndex + pinnedIndices)
            .filter { it in 0 until size }
            .distinct()
        val remaining = orderRemaining((0 until size).filterNot(fixed::contains))
        return (fixed + remaining).toIntArray()
    }

    /**
     * Moves each upcoming online pick right behind its anchor song. A pick whose anchor already played, or is gone,
     * comes next instead, in the order the picks were scheduled.
     */
    fun withScheduledPicks(
        order: IntArray,
        currentIndex: Int,
        mediaIds: List<String>,
        anchorsByPick: Map<String, String>,
    ): IntArray {
        if (anchorsByPick.isEmpty() || !isPermutation(order, mediaIds.size)) return order
        val list = order.toMutableList()
        val currentPosition = list.indexOf(currentIndex)
        if (currentPosition < 0) return order
        val upcoming = anchorsByPick.mapNotNull { (pick, anchor) ->
            val pickIndex = mediaIds.indexOf(pick)
            if (pickIndex < 0 || list.indexOf(pickIndex) <= currentPosition) null else pickIndex to anchor
        }
        if (upcoming.isEmpty()) return order
        upcoming.forEach { (pickIndex, _) -> list.remove(pickIndex) }
        var nextSlot = currentPosition + 1
        upcoming.forEach { (pickIndex, anchor) ->
            val anchorPosition = (currentPosition + 1 until list.size).firstOrNull { mediaIds[list[it]] == anchor }
            val insertAt = anchorPosition?.plus(1) ?: nextSlot
            list.add(insertAt, pickIndex)
            if (insertAt <= nextSlot) nextSlot++
        }
        return list.toIntArray()
    }

    fun isPermutation(order: IntArray, size: Int): Boolean {
        if (order.size != size) return false
        val seen = BooleanArray(size)
        for (index in order) {
            if (index !in 0 until size || seen[index]) return false
            seen[index] = true
        }
        return true
    }

    fun restoredPlayedStableIds(
        snapshot: List<SmartShuffleQueueSnapshot>,
        traversalOrder: IntArray,
        currentQueueIndex: Int,
    ): List<String> {
        if (!isPermutation(traversalOrder, snapshot.size)) return emptyList()
        val currentPosition = traversalOrder.indexOf(currentQueueIndex)
        if (currentPosition <= 0) return emptyList()
        return traversalOrder.take(currentPosition).mapNotNull { snapshot.getOrNull(it)?.stableId }
    }

    fun restoredSessionSeed(
        snapshot: List<SmartShuffleQueueSnapshot>,
        traversalOrder: IntArray,
    ): Long {
        var hash = 1_125_899_906_842_597L
        snapshot.forEach { hash = 31L * hash + it.stableId.hashCode() }
        traversalOrder.forEach { hash = 31L * hash + it }
        return hash
    }

    fun stableQueueId(snapshot: List<SmartShuffleQueueSnapshot>): String =
        snapshot.fold(1_125_899_906_842_597L) { hash, item -> 31L * hash + item.stableId.hashCode() }
            .toULong().toString(16)

    private fun detectSingleMove(oldIds: List<String>, newIds: List<String>): String? =
        newIds.indices.firstNotNullOfOrNull { newIndex ->
            val candidate = newIds[newIndex]
            val oldIndex = oldIds.indexOf(candidate)
            if (oldIndex == newIndex || oldIndex < 0) return@firstNotNullOfOrNull null
            val withoutOld = oldIds.toMutableList().also { it.removeAt(oldIndex) }
            val withoutNew = newIds.toMutableList().also { it.removeAt(newIndex) }
            candidate.takeIf { withoutOld == withoutNew }
        }
}
