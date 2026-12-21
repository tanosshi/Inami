package com.tanos.inami.feature.streaming.download

import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.AnimationSpeed

data class DownloadsUiState(
    val items: List<DownloadItem> = emptyList(),
    val loaded: Boolean = false,
    val wifiOnly: Boolean = false,
    val onMeteredNetwork: Boolean = false,
    val maxConcurrentDownloads: Int = com.tanos.inami.model.DEFAULT_MAX_CONCURRENT_DOWNLOADS,
    /** Persisted SAF tree the user picked for downloads; null until chosen in Settings. */
    val downloadTreeUri: String? = null,
    val folderProblem: DownloadFolderProblem? = null,
    val defaultFormat: DownloadFormat = DownloadFormat.MP3,
    val allowLossyToFlac: Boolean = false,
    val animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    val message: String? = null,
    val activityStatus: String? = null,
) {
    val waitingForWifi: Boolean get() = wifiOnly && onMeteredNetwork

    /** A download tapped now can be saved; otherwise the folder is asked for first. */
    val folderReady: Boolean get() = !downloadTreeUri.isNullOrBlank() && folderProblem == null
}
