package com.tanos.inami.feature.streaming.download

import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.AnimationSpeed

data class DownloadsUiState(
    val items: List<DownloadItem> = emptyList(),
    /** Persisted SAF tree the user picked for downloads; null until chosen in Settings. */
    val downloadTreeUri: String? = null,
    val defaultFormat: DownloadFormat = DownloadFormat.MP3,
    val allowLossyToFlac: Boolean = false,
    val animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    val message: String? = null,
    val activityStatus: String? = null,
)
