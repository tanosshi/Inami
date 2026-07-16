package com.tanos.inami.feature.shell

internal fun containsUnseenDownloads(
    activeDownloadIds: Set<String>,
    seenDownloadIds: Collection<String>,
): Boolean = activeDownloadIds.any { it !in seenDownloadIds }

internal fun retainActiveDownloadIds(
    seenDownloadIds: List<String>,
    activeDownloadIds: Set<String>,
): List<String> = seenDownloadIds.filter { it in activeDownloadIds }

internal fun markDownloadsSeen(
    seenDownloadIds: List<String>,
    activeDownloadIds: Set<String>,
): List<String> = (seenDownloadIds + activeDownloadIds).distinct()
