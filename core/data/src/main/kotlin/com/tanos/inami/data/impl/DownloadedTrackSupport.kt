package com.tanos.inami.data.impl

import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ScanSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val SCAN_START_TIMEOUT_MS = 10_000L
private const val SCAN_SETTLE_TIMEOUT_MS = 180_000L

suspend fun LibraryRepository.rescanAndAwaitSettled() {
    val states = observeScanState()
    rescan(ScanSource.SAF_TREE)
    withTimeoutOrNull(SCAN_SETTLE_TIMEOUT_MS) {
        val started = withTimeoutOrNull(SCAN_START_TIMEOUT_MS) {
            states.first { it is ScanState.Scanning }
        } != null
        if (started) states.first { it is ScanState.Done || it is ScanState.Error }
    }
}

internal fun singleTrackM3u(title: String, artist: String?, durationMs: Long, location: String): String =
    buildString {
        appendLine("#EXTM3U")
        append("#EXTINF:").append(durationMs / 1_000L).append(',')
        if (!artist.isNullOrBlank()) append(artist).append(" - ")
        appendLine(title)
        appendLine(location)
    }

/** Part of the download for the user, so it doesn't show as a job of its own. */
internal suspend fun MetadataRepository.enrichDownloadedTrack(
    settings: AppSettings,
    songId: Long,
    track: RemoteTrack,
) {
    val customCategories = settings.customMetadataProviders
        .filter { it.enabled }
        .mapTo(mutableSetOf()) { it.category }
    if (settings.metadataEnricherOptions.isEmpty() && customCategories.isEmpty()) return
    enrichQuietly(
        songId = songId,
        input = MetadataInput(
            title = track.title,
            artist = track.artist.orEmpty(),
            album = track.album.orEmpty(),
            durationMs = track.durationMs,
            sourceUrl = track.sourceUrl,
        ),
        options = settings.metadataEnricherOptions,
        customProviderCategories = customCategories.takeIf { it.isNotEmpty() },
    )
}
