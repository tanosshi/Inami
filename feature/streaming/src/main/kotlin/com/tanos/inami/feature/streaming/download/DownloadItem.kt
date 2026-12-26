package com.tanos.inami.feature.streaming.download

import com.tanos.inami.model.DownloadState

data class DownloadItem(
    val id: String,
    val title: String,
    val state: DownloadState,
    val waitsForWifi: Boolean = false,
)

internal val DownloadState.isPausable: Boolean
    get() = this is DownloadState.Queued || this is DownloadState.Running

/** The groups of the Downloads page, in the order they are shown. */
internal enum class DownloadSection(val title: String) {
    ATTENTION("Needs attention"),
    RUNNING("Downloading"),
    QUEUED("Up next"),
    PAUSED("Paused"),
    STOPPED("Stopped"),
    SAVED("Saved"),
    ;

    companion object {
        fun of(state: DownloadState): DownloadSection = when (state) {
            is DownloadState.Failed, is DownloadState.WaitingForPermission -> ATTENTION
            is DownloadState.Running -> RUNNING
            DownloadState.Queued -> QUEUED
            DownloadState.Paused -> PAUSED
            DownloadState.Cancelled -> STOPPED
            is DownloadState.Completed -> SAVED
        }
    }
}

internal data class DownloadGroup(
    val section: DownloadSection,
    val items: List<DownloadItem>,
    /** Rows of the group, not only the visible ones. */
    val total: Int,
) {
    val hidden: Int get() = total - items.size
}

/** Long groups show their first rows until they are in [expanded], so the groups below stay within reach. */
internal fun List<DownloadItem>.toGroups(expanded: Set<DownloadSection>): List<DownloadGroup> {
    val bySection = groupBy { DownloadSection.of(it.state) }
    return DownloadSection.entries.mapNotNull { section ->
        val all = bySection[section] ?: return@mapNotNull null
        // Nothing follows the saved songs, and what runs is never hidden.
        val whole = section == DownloadSection.SAVED || section == DownloadSection.RUNNING ||
            section in expanded || all.size <= GROUP_PREVIEW + 1
        DownloadGroup(section, if (whole) all else all.take(GROUP_PREVIEW), all.size)
    }
}

internal const val GROUP_PREVIEW = 5

internal data class DownloadCounts(
    val running: Int = 0,
    val queued: Int = 0,
    /** Part of [queued]. */
    val waitingForWifi: Int = 0,
    val paused: Int = 0,
    val saved: Int = 0,
    val stopped: Int = 0,
    val failed: Int = 0,
    /** Held back until a download folder is chosen. */
    val waitingForFolder: Int = 0,
    /** The parts of the running songs that are done, as songs. */
    val progressSum: Float = 0f,
    val bytesPerSecond: Long = 0L,
) {
    val active: Int get() = running + queued
    val remaining: Int get() = active + paused
    val attention: Int get() = failed + waitingForFolder
    val finished: Int get() = saved + stopped + attention
    val allWaitForWifi: Boolean get() = active > 0 && waitingForWifi == active

    companion object {
        fun of(items: List<DownloadItem>): DownloadCounts {
            var running = 0
            var queued = 0
            var waitingForWifi = 0
            var paused = 0
            var saved = 0
            var stopped = 0
            var failed = 0
            var waitingForFolder = 0
            var progressSum = 0f
            var bytesPerSecond = 0L
            items.forEach { item ->
                if (item.waitsForWifi) waitingForWifi++
                when (val state = item.state) {
                    is DownloadState.Running -> {
                        running++
                        progressSum += state.progress.coerceIn(0f, 1f)
                        bytesPerSecond += state.bytesPerSecond.coerceAtLeast(0L)
                    }
                    DownloadState.Queued -> queued++
                    DownloadState.Paused -> paused++
                    is DownloadState.Completed -> saved++
                    is DownloadState.Failed -> failed++
                    is DownloadState.WaitingForPermission -> waitingForFolder++
                    DownloadState.Cancelled -> stopped++
                }
            }
            return DownloadCounts(
                running = running,
                queued = queued,
                waitingForWifi = waitingForWifi,
                paused = paused,
                saved = saved,
                stopped = stopped,
                failed = failed,
                waitingForFolder = waitingForFolder,
                progressSum = progressSum,
                bytesPerSecond = bytesPerSecond,
            )
        }
    }
}

/**
 * How far a batch is. [batchSize] is the most songs that were left at once, so a finished song moves the bar
 * forward instead of leaving the average.
 */
internal fun batchProgress(counts: DownloadCounts, batchSize: Int): Float {
    val size = maxOf(batchSize, counts.remaining)
    if (size == 0) return 0f
    return ((size - counts.remaining + counts.progressSum) / size).coerceIn(0f, 1f)
}

internal fun songs(count: Int): String = if (count == 1) "1 song" else "$count songs"
