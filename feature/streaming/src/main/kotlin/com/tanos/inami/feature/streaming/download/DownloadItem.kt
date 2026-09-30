package com.tanos.inami.feature.streaming.download

import com.tanos.inami.model.DownloadState

data class DownloadItem(
    val id: String,
    val title: String,
    val state: DownloadState,
)
