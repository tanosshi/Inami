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

internal val DownloadState.isFinished: Boolean
    get() = this is DownloadState.Completed || this is DownloadState.Failed ||
        this is DownloadState.Cancelled || this is DownloadState.WaitingForPermission

internal enum class DownloadFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    SAVED("Saved"),
    ISSUES("Issues"),
    ;

    fun accepts(state: DownloadState): Boolean = when (this) {
        ALL -> true
        ACTIVE -> state.isPausable || state == DownloadState.Paused
        SAVED -> state is DownloadState.Completed
        ISSUES -> state is DownloadState.Failed || state is DownloadState.WaitingForPermission || state == DownloadState.Cancelled
    }
}

internal data class DownloadCounts(
    val running: Int = 0,
    val queued: Int = 0,
    /** Part of [queued]. */
    val waitingForWifi: Int = 0,
    val paused: Int = 0,
    val saved: Int = 0,
    val failed: Int = 0,
    val issues: Int = 0,
    val overallProgress: Float = 0f,
    val anyIndeterminate: Boolean = false,
) {
    val active: Int get() = running + queued
    val finished: Int get() = saved + issues

    fun countFor(filter: DownloadFilter, total: Int): Int = when (filter) {
        DownloadFilter.ALL -> total
        DownloadFilter.ACTIVE -> active + paused
        DownloadFilter.SAVED -> saved
        DownloadFilter.ISSUES -> issues
    }

    companion object {
        fun of(items: List<DownloadItem>): DownloadCounts {
            var running = 0
            var queued = 0
            var waitingForWifi = 0
            var paused = 0
            var saved = 0
            var failed = 0
            var issues = 0
            var progressSum = 0f
            var indeterminate = false
            items.forEach { item ->
                if (item.waitsForWifi) waitingForWifi++
                when (val state = item.state) {
                    is DownloadState.Running -> {
                        running++
                        progressSum += state.progress.coerceIn(0f, 1f)
                        if (state.totalBytes == null) indeterminate = true
                    }
                    DownloadState.Queued -> queued++
                    DownloadState.Paused -> paused++
                    is DownloadState.Completed -> saved++
                    is DownloadState.Failed -> {
                        failed++
                        issues++
                    }
                    is DownloadState.WaitingForPermission, DownloadState.Cancelled -> issues++
                }
            }
            val active = running + queued
            return DownloadCounts(
                running = running,
                queued = queued,
                waitingForWifi = waitingForWifi,
                paused = paused,
                saved = saved,
                failed = failed,
                issues = issues,
                overallProgress = if (active == 0) 0f else progressSum / active,
                anyIndeterminate = indeterminate || (running == 0 && queued > 0),
            )
        }
    }
}
