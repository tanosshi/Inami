package com.tanos.inami.feature.shell.settings.songinfo

import com.tanos.inami.data.EnrichingSong
import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.SongInfoCounts
import com.tanos.inami.model.CustomProviderCategory

/** What the card at the top of the Song info page says. */
internal sealed interface SongInfoCard {
    data object Loading : SongInfoCard

    /** The library is empty; [adding] while a scan is still filling it. */
    data class NoSongs(val adding: Boolean) : SongInfoCard

    data class NoSources(val songs: Int) : SongInfoCard

    data class Missing(
        val songs: Int,
        val missing: Int,
        val byKind: Map<CustomProviderCategory, Int>,
        val notFound: Int,
    ) : SongInfoCard

    data class Running(
        val done: Int,
        val total: Int,
        val active: List<EnrichingSong>,
        /** False for a lookup of one song, which ends by itself. */
        val canStop: Boolean,
    ) : SongInfoCard

    data class Busy(val source: String?, val resumesAtMillis: Long, val done: Int, val total: Int) : SongInfoCard

    data class Offline(val done: Int, val total: Int) : SongInfoCard

    data class Paused(val done: Int, val total: Int) : SongInfoCard

    data class Stopped(val reason: String, val done: Int, val total: Int) : SongInfoCard

    data class NotFound(val songs: Int, val notFound: Int) : SongInfoCard

    data class Complete(val songs: Int, val kinds: Set<CustomProviderCategory>) : SongInfoCard
}

internal fun songInfoCard(
    counts: SongInfoCounts?,
    kinds: Set<CustomProviderCategory>,
    scanning: Boolean,
    status: EnrichmentStatus,
    run: EnrichmentRunSnapshot?,
): SongInfoCard {
    val open = run?.takeIf { it.isActive }
    val processing = status as? EnrichmentStatus.Processing
    val total = processing?.total?.takeIf { it > 0 } ?: run?.totalSongs ?: 0
    val done = (if (processing != null && processing.total > 0) processing.completed else run?.completedSongs ?: 0).coerceIn(0, total)
    return when {
        processing != null -> SongInfoCard.Running(
            done = done,
            total = total,
            active = processing.active.ifEmpty { listOf(EnrichingSong(processing.song, processing.step)) },
            canStop = open != null,
        )
        status is EnrichmentStatus.Waiting -> when (status.cause) {
            EnrichmentStatus.Waiting.Cause.OFFLINE -> SongInfoCard.Offline(done, total)
            EnrichmentStatus.Waiting.Cause.BUSY_SOURCE -> SongInfoCard.Busy(status.source, status.resumesAtMillis, done, total)
            EnrichmentStatus.Waiting.Cause.STARTING -> SongInfoCard.Running(done, total, emptyList(), canStop = true)
        }
        status is EnrichmentStatus.Paused || open?.state == EnrichmentRunState.PAUSED -> SongInfoCard.Paused(done, total)
        status is EnrichmentStatus.Failed -> SongInfoCard.Stopped(status.message, done, total)
        run?.state == EnrichmentRunState.FAILED -> SongInfoCard.Stopped("Something went wrong on the way", done, total)
        // After a restart the work is queued again before it reports anything.
        open != null -> SongInfoCard.Running(done, total, emptyList(), canStop = true)
        counts == null -> SongInfoCard.Loading
        counts.songs == 0 -> SongInfoCard.NoSongs(adding = scanning)
        kinds.isEmpty() -> SongInfoCard.NoSources(counts.songs)
        counts.missing > 0 -> SongInfoCard.Missing(counts.songs, counts.missing, counts.missingByKind.filterValues { it > 0 }, counts.missed)
        counts.missed > 0 -> SongInfoCard.NotFound(counts.songs, counts.missed)
        else -> SongInfoCard.Complete(counts.songs, kinds)
    }
}
