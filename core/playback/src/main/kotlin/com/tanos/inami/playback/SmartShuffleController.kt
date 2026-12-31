package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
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
import com.tanos.inami.data.analysis.LoudnessProbe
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
    private val player: SwitchablePlayer,
    private val repository: SmartShuffleRepository,
    private val scope: CoroutineScope,
    private val defaultDispatcher: CoroutineDispatcher,
    private val now: () -> Long = System::currentTimeMillis,
    private val nextSeed: () -> Long = { Random.nextLong() },
    private val loudnessProbe: LoudnessProbe? = null,
    private val pickSchedule: OnlinePickSchedule? = null,
    private val readiness: SmartShuffleReadiness? = null,
) {
    private var scheduleJob: Job? = null
    private var enabled = false
    private var queueGeneration = 0L
    private var sessionSeed = nextSeed()
    private var planningJob: Job? = null
    private var probeJob: Job? = null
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
    private var preparing = false
    private var heldForPlan = false
    private var planAttempts = 0
    private var beforeQueueChange: PlannedPosition? = null

    private val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            reconcileQueue()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (applyingOrder) return
            if (shuffleModeEnabled) {
                startSessionAtCurrentSong()
                requestPlan(force = true)
            } else {
                cancelPlan()
            }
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

    private var windDown = false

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

    private fun applyScheduleToCurrentOrder() {
        val order = currentOrder ?: return
        if (applyingOrder || !enabled || !player.shuffleModeEnabled) return
        val scheduled = scheduled(order)
        if (scheduled.contentEquals(order)) return
        applyingOrder = true
        try {
            player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(scheduled.copyOf(), sessionSeed)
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
        clearPreparing()
        cancelProbe()
        scheduleJob?.cancel()
        scheduleJob = null
        player.removeListener(listener)
    }

    fun setWindDown(value: Boolean) {
        if (windDown == value) return
        windDown = value
        requestPlan(force = true)
    }

    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        if (!player.shuffleModeEnabled || player.mediaItemCount < 2) return
        if (value) {
            startSessionAtCurrentSong()
            requestPlan(force = true)
            if (planningJob?.isActive != true) clearPreparing()
        } else {
            clearPreparing()
            applyOrdinaryShuffle()
        }
    }

    /**
     * Shuffle being switched on is a new order for the song playing now. What the previous session played must not
     * hold the front of the queue, and a fresh seed means the order it replaces is never produced again.
     */
    private fun startSessionAtCurrentSong() {
        cancelPlan()
        playedStableIds.clear()
        currentOrder = null
        smartPrefixEndExclusive = 0
        sessionSeed = nextSeed()
        queueGeneration++
    }

    private fun reconcileQueue() {
        beforeQueueChange = plannedPosition()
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
        if (updated.isEmpty() || old.isEmpty() || mutation.replacedQueue) {
            resetSession(updated, newCurrent)
            if (player.shuffleModeEnabled && enabled && player.repeatMode != Player.REPEAT_MODE_ONE) {
                // A queue that has no order yet is built before it plays, never while it is being looked at.
                requestPlan(force = true, hold = updated.isNotEmpty())
            }
            return
        }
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
        if (!player.shuffleModeEnabled) return
        if (!enabled) {
            val chosen = mutation.playNextStableIds + listOfNotNull(mutation.movedStableId)
            if (chosen.isNotEmpty()) keepPinnedNext(chosen) else keepNewSongsAhead(old)
            return
        }
        when {
            mutation.playNextStableIds.isNotEmpty() || mutation.movedStableId != null -> applyPinnedOrderImmediately()
            currentOrder == null -> requestPlan(force = true)
            else -> applyMutationOrder(old)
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
        cancelProbe()
    }

    private fun handleTransition(mediaItem: MediaItem?, reason: Int) {
        val nextId = snapshot.getOrNull(player.currentMediaItemIndex)?.stableId
        val planned = when (reason) {
            Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> beforeQueueChange
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> plannedPosition()
            else -> null
        }
        beforeQueueChange = null
        val jumped = planned != null && currentOrder != null && nextId != null &&
            nextId != planned.stableId && nextId !in planned.neighbours
        val previousId = if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && planned != null) {
            planned.stableId
        } else {
            currentStableId
        }
        if (previousId != null && nextId != null && previousId != nextId) {
            updateTraversal(previousId, nextId)
            recordHistory(previousId)
            if (!jumped) recordTransition(previousId, nextId, reason)
            pinnedStableIds.remove(nextId)
        }
        currentStableId = nextId

        if (jumped && enabled && player.shuffleModeEnabled && player.repeatMode != Player.REPEAT_MODE_ONE) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                startSessionAtCurrentSong()
                requestPlan(force = true, hold = true)
            } else {
                queueGeneration++
                requestPlan(force = true)
            }
            return
        }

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
        if (order.indexOf(player.currentMediaItemIndex) < 0) requestPlan(force = false)
    }

    private fun plannedPosition(): PlannedPosition? {
        val stableId = currentStableId ?: return null
        val order = currentOrder ?: return null
        val queueIndex = snapshot.firstOrNull { it.stableId == stableId }?.queueIndex ?: return null
        val position = order.indexOf(queueIndex)
        if (position < 0) return null
        val neighbours = listOfNotNull(order.getOrNull(position - 1), order.getOrNull(position + 1))
            .mapNotNullTo(HashSet(2)) { snapshot.getOrNull(it)?.stableId }
        return PlannedPosition(stableId, neighbours)
    }

    private fun updateTraversal(previousId: String, nextId: String) {
        val priorPosition = playedStableIds.indexOf(nextId)
        if (priorPosition >= 0) {
            while (playedStableIds.size > priorPosition) playedStableIds.removeAt(playedStableIds.lastIndex)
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

    private fun requestPlan(force: Boolean, hold: Boolean = false) {
        if (!enabled || !player.shuffleModeEnabled || player.repeatMode == Player.REPEAT_MODE_ONE) return
        if (player.mediaItemCount < 2 || player.currentMediaItemIndex !in 0 until player.mediaItemCount) return
        if (!force && planningJob?.isActive == true) return

        val request = buildRequest() ?: return
        val expectedCurrentId = currentStableId
        val startedAtNs = System.nanoTime()
        markPreparing(hold)
        val attempt = ++planAttempts
        planningJob?.cancel()
        planningJob = scope.launch {
            try {
                val result = withContext(defaultDispatcher) {
                    repository.createPlan(request).let {
                        PlanResult(
                            it.orderedQueueIndices,
                            it.smartPrefixLength,
                            it.randomSeed,
                            it.reasonsByQueueIndex,
                        )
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
                        replanReason = if (force) "INVALIDATED" else "INITIAL",
                    ),
                )
                applyOrder(result)
                probeUpcoming(result.order)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: IllegalArgumentException) {
                applyOrdinaryShuffle()
            } finally {
                if (attempt == planAttempts) clearPreparing()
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
            windDown = windDown,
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
            if (!playerTraversalOrder().contentEquals(order)) {
                player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(order, result.seed)
            }
            currentOrder = order.copyOf()
            val prefixStart = order.indexOf(player.currentMediaItemIndex).coerceAtLeast(0)
            smartPrefixEndExclusive = (prefixStart + 1 + result.smartPrefixLength)
                .coerceAtMost(order.size)
        } finally {
            applyingOrder = false
        }
        clearPreparing()
    }

    private fun applyPinnedOrderImmediately() {
        val indexByStableId = snapshot.associate { it.stableId to it.queueIndex }
        val order = scheduled(
            SmartShuffleQueuePolicy.pinnedOrder(
                size = player.mediaItemCount,
                playedIndices = playedStableIds.mapNotNull(indexByStableId::get),
                currentIndex = player.currentMediaItemIndex,
                pinnedIndices = pinnedStableIds.mapNotNull(indexByStableId::get),
                plannedOrder = currentOrder,
            ),
        )
        applyingOrder = true
        try {
            player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(order, sessionSeed)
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
            player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(order, seed)
            currentOrder = null
            smartPrefixEndExclusive = 0
        } finally {
            applyingOrder = false
        }
    }

    /** "Play next" in ordinary shuffle: the chosen songs follow the current one, the rest of the order stays. */
    private fun keepPinnedNext(chosen: List<String>) {
        val order = playerTraversalOrder()
        if (!SmartShuffleQueuePolicy.isPermutation(order, player.mediaItemCount)) return
        val at = order.indexOf(player.currentMediaItemIndex)
        if (at < 0) return
        val indexByStableId = snapshot.associate { it.stableId to it.queueIndex }
        val next = SmartShuffleQueuePolicy.pinnedOrder(
            size = order.size,
            // The player may have put the chosen songs behind the current one, among those that played.
            playedIndices = order.take(at) - chosen.mapNotNull(indexByStableId::get).toSet(),
            currentIndex = player.currentMediaItemIndex,
            pinnedIndices = pinnedStableIds.mapNotNull(indexByStableId::get),
            plannedOrder = order,
        )
        if (next.contentEquals(order)) return
        applyingOrder = true
        try {
            player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(next, sessionSeed)
        } finally {
            applyingOrder = false
        }
    }

    /** The player's own shuffle drops new songs at random places, also behind the current one, where they would never play. */
    private fun keepNewSongsAhead(old: List<SmartShuffleQueueSnapshot>) {
        val order = playerTraversalOrder()
        if (!SmartShuffleQueuePolicy.isPermutation(order, player.mediaItemCount)) return
        val known = old.mapTo(HashSet(old.size), SmartShuffleQueueSnapshot::stableId)
        val next = SmartShuffleQueuePolicy.withNewAhead(order, player.currentMediaItemIndex) { index ->
            snapshot.getOrNull(index)?.stableId !in known
        }
        if (next.contentEquals(order)) return
        applyingOrder = true
        try {
            player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(next, sessionSeed)
        } finally {
            applyingOrder = false
        }
    }

    private fun cancelPlan() {
        planningJob?.cancel()
        planningJob = null
        planAttempts++
        clearPreparing()
    }

    /**
     * A song joining or leaving the queue changes what exists, not the plan: survivors keep their relative order, an
     * entry swapped in place keeps its slot, and anything new is added at the end before online picks move behind
     * their anchor. The queue never reshuffles because one song came or went.
     */
    private fun applyMutationOrder(old: List<SmartShuffleQueueSnapshot>) {
        val order = currentOrder
        val indexByStableId = snapshot.associate { it.stableId to it.queueIndex }
        val oldStableIds = old.mapTo(HashSet(old.size), SmartShuffleQueueSnapshot::stableId)
        val remapped = if (order != null && SmartShuffleQueuePolicy.isPermutation(order, old.size)) {
            val used = HashSet<Int>(snapshot.size)
            val kept = ArrayList<Int>(snapshot.size)
            order.forEach { oldIndex ->
                val keptId = old.getOrNull(oldIndex)?.stableId?.let(indexByStableId::get)
                if (keptId != null) {
                    if (used.add(keptId)) kept += keptId
                    return@forEach
                }
                val replacedInPlace = snapshot.getOrNull(oldIndex)
                    ?.takeIf { it.stableId !in oldStableIds && used.add(it.queueIndex) }
                if (replacedInPlace != null) kept += replacedInPlace.queueIndex
            }
            snapshot.forEach { if (used.add(it.queueIndex)) kept += it.queueIndex }
            kept.toIntArray()
        } else {
            playerTraversalOrder().takeIf { SmartShuffleQueuePolicy.isPermutation(it, player.mediaItemCount) } ?: return
        }
        val boundaryStableId = old.getOrNull(smartPrefixEndExclusive)?.stableId
        val next = scheduled(remapped)
        currentOrder = next
        smartPrefixEndExclusive = boundaryStableId
            ?.let { id -> next.indexOfFirst { snapshot.getOrNull(it)?.stableId == id } }
            ?.takeIf { it >= 0 }
            ?: (next.indexOf(player.currentMediaItemIndex) + 1).coerceIn(0, next.size)
        if (playerTraversalOrder().contentEquals(next)) return
        applyingOrder = true
        try {
            player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(next.copyOf(), sessionSeed)
        } finally {
            applyingOrder = false
        }
    }

    private fun markPreparing(hold: Boolean) {
        if (!preparing) {
            preparing = true
            readiness?.setPreparing(true)
        }
        if (hold && !heldForPlan && player.playWhenReady && player.isPlaying) {
            heldForPlan = true
            player.pause()
        }
    }

    private fun clearPreparing() {
        if (preparing) {
            preparing = false
            readiness?.setPreparing(false)
        }
        if (heldForPlan) {
            heldForPlan = false
            if (player.playbackState != Player.STATE_ENDED) player.play()
        }
    }

    private fun restoreDriftedOrder() {
        val order = currentOrder ?: return
        if (applyingOrder || !enabled || !player.shuffleModeEnabled) return
        if (!SmartShuffleQueuePolicy.isPermutation(order, player.mediaItemCount)) return
        if (playerTraversalOrder().contentEquals(order)) return
        applyingOrder = true
        try {
            player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(order.copyOf(), sessionSeed)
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

    private fun probeUpcoming(order: IntArray) {
        val probe = loudnessProbe ?: return
        if (probeJob?.isActive == true) return
        val start = order.indexOf(player.currentMediaItemIndex)
        if (start < 0) return
        val targets = (start until minOf(order.size, start + 1 + PROBE_AHEAD)).mapNotNull { position ->
            val item = player.getMediaItemAt(order[position])
            val songId = localSongId(item) ?: return@mapNotNull null
            val uri = item.localConfiguration?.uri ?: return@mapNotNull null
            if (loudnessOf(item) != null) null else LoudnessProbe.Target(songId, uri)
        }
        if (targets.isEmpty()) return
        probeJob = scope.launch { probe.measure(targets) }
    }

    private fun cancelProbe() {
        probeJob?.cancel()
        probeJob = null
    }

    private fun mediaIds(): List<String> =
        List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }

    private fun localSongId(item: MediaItem): Long? =
        item.mediaId.toLongOrNull().takeIf { MediaItemMapper.sourceOf(item) == SongSource.LOCAL }

    private class PlannedPosition(val stableId: String, val neighbours: Set<String>)

    private data class PlanResult(
        val order: IntArray,
        val smartPrefixLength: Int,
        val seed: Long,
        val reasonsByQueueIndex: Map<Int, SmartShuffleReason>,
    )

    private companion object {
        const val MAX_HISTORY_SIZE = 100
        const val EARLY_SKIP_THRESHOLD_MS = 30_000L
        const val PROBE_AHEAD = 6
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
        plannedOrder: IntArray?,
    ): IntArray {
        val head = (playedIndices + currentIndex).filter { it in 0 until size }.distinct()
        val pinned = pinnedIndices.filter { it in 0 until size && it !in head }.distinct()
        val fixed = (head + pinned).toSet()
        val planned = plannedOrder?.takeIf { isPermutation(it, size) }?.toList() ?: (0 until size).toList()
        return (head + pinned + planned.filterNot { it in fixed }).toIntArray()
    }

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

    /** [order] with the songs that are new and landed before [currentIndex] moved to the end. */
    inline fun withNewAhead(order: IntArray, currentIndex: Int, isNew: (Int) -> Boolean): IntArray {
        val current = order.indexOf(currentIndex)
        if (current <= 0) return order
        val (missed, heard) = order.take(current).partition { it != currentIndex && isNew(it) }
        if (missed.isEmpty()) return order
        return (heard + order.drop(current) + missed).toIntArray()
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
