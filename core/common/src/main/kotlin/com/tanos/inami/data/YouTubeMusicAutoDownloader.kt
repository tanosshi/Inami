package com.tanos.inami.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** The two auto-download switches; [LIKED] covers only the Liked songs playlist. */
enum class AutoDownloadScope { PLAYLISTS, LIKED }

sealed interface AutoDownloadActivity {
    data object Idle : AutoDownloadActivity

    data class Preparing(val done: Int, val total: Int) : AutoDownloadActivity

    data object Undoing : AutoDownloadActivity
}

data class YouTubeMusicAutoDownloadState(
    val playlists: AutoDownloadActivity = AutoDownloadActivity.Idle,
    val liked: AutoDownloadActivity = AutoDownloadActivity.Idle,
    val manual: AutoDownloadActivity = AutoDownloadActivity.Idle,
) {
    operator fun get(scope: AutoDownloadScope): AutoDownloadActivity = when (scope) {
        AutoDownloadScope.PLAYLISTS -> playlists
        AutoDownloadScope.LIKED -> liked
    }
}

/**
 * Owns "Download all playlist songs" and "Download liked songs". The latest switch position always wins:
 * switching off cancels the run in progress, cancels its downloads and undoes every playlist change it made.
 */
interface YouTubeMusicAutoDownloader {
    val state: StateFlow<YouTubeMusicAutoDownloadState>

    /** One-off results meant for a snackbar. */
    val messages: Flow<String>

    /** Finishes an undo that a process death interrupted. Safe to call more than once. */
    fun start()

    fun setEnabled(scope: AutoDownloadScope, enabled: Boolean)

    /** "Download everything now": ignored while a previous request is still preparing. */
    fun downloadAllNow()
}
