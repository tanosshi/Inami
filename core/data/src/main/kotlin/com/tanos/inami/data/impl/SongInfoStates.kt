package com.tanos.inami.data.impl

import com.tanos.inami.data.EnrichmentMode
import com.tanos.inami.data.EnrichmentRequest
import com.tanos.inami.data.SongInfoCounts
import com.tanos.inami.data.SongInfoState
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongInfoCode
import com.tanos.inami.database.SongInfoCodes
import com.tanos.inami.database.SongInfoGroupRow
import com.tanos.inami.database.SongInfoRow
import com.tanos.inami.database.SongInfoStateEntity
import com.tanos.inami.database.SongInfoTries
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomProviderCategory.ARTIST_COVERS
import com.tanos.inami.model.CustomProviderCategory.COMMENTS
import com.tanos.inami.model.CustomProviderCategory.COVERS
import com.tanos.inami.model.CustomProviderCategory.LYRICS
import com.tanos.inami.model.CustomProviderCategory.TAGS
import java.util.concurrent.TimeUnit

/** New songs whose sources didn't answer are tried again by themselves at most this often. */
private val AUTOMATIC_RETRY_MS = TimeUnit.DAYS.toMillis(1)

/** The kinds of this song that [request] is about, out of the [kinds] that have a source. */
internal fun SongInfoRow.wantedKinds(
    request: EnrichmentRequest,
    kinds: Set<CustomProviderCategory>,
): Set<CustomProviderCategory> {
    if (request.mode == EnrichmentMode.AUTOMATIC && !isNew) return emptySet()
    val open = kinds.filter { tries.at(it) < request.askedAtMillis }
    val wanted = open.filterTo(LinkedHashSet()) { kind ->
        val code = codes.of(kind)
        when (request.mode) {
            EnrichmentMode.EVERYTHING -> true
            EnrichmentMode.MISSES -> code == SongInfoCode.NOT_FOUND || code == SongInfoCode.FAILED
            EnrichmentMode.MISSING -> code == SongInfoCode.UNKNOWN || code == SongInfoCode.FAILED
            EnrichmentMode.AUTOMATIC -> code == SongInfoCode.UNKNOWN ||
                (code == SongInfoCode.FAILED && tries.at(kind) < request.askedAtMillis - AUTOMATIC_RETRY_MS)
        }
    }
    // The first lookup also settles title and artist, which every other source searches by.
    if (wanted.isNotEmpty() && isNew && TAGS in open) wanted += TAGS
    return wanted
}

internal fun List<SongInfoGroupRow>.toCounts(
    sources: Set<CustomProviderCategory>,
    chosen: Set<CustomProviderCategory> = sources,
): SongInfoCounts = SongInfoCounts(
    songs = sumOf { it.songs },
    missing = sumOf { group -> if (chosen.any { group.codes.isMissing(it) }) group.songs else 0 },
    missingByKind = sources.associateWith { kind -> sumOf { if (it.codes.isMissing(kind)) it.songs else 0 } },
    missed = sumOf { group -> if (sources.any { group.codes.of(it) >= SongInfoCode.NOT_FOUND }) group.songs else 0 },
)

private fun SongInfoCodes.isMissing(kind: CustomProviderCategory): Boolean =
    of(kind).let { it == SongInfoCode.UNKNOWN || it == SongInfoCode.FAILED }

internal fun SongInfoCodes.of(kind: CustomProviderCategory): Int = when (kind) {
    LYRICS -> lyrics
    COVERS -> covers
    ARTIST_COVERS -> artistPhotos
    TAGS -> tags
    COMMENTS -> comments
}

internal fun SongInfoCodes.stateOf(kind: CustomProviderCategory): SongInfoState = when (of(kind)) {
    SongInfoCode.FOUND -> SongInfoState.FOUND
    SongInfoCode.NOT_FOUND -> SongInfoState.NOT_FOUND
    SongInfoCode.FAILED -> SongInfoState.FAILED
    else -> SongInfoState.UNKNOWN
}

private fun SongInfoTries.at(kind: CustomProviderCategory): Long = when (kind) {
    LYRICS -> lyricsAt
    COVERS -> coversAt
    ARTIST_COVERS -> artistPhotosAt
    TAGS -> tagsAt
    COMMENTS -> commentsAt
}

/** The rows a finished lookup of [kinds] leaves behind. */
internal fun songInfoRows(
    stored: MetadataCacheEntity,
    hasComments: Boolean,
    kinds: Set<CustomProviderCategory>,
    unanswered: Set<CustomProviderCategory>,
    nowMs: Long,
): List<SongInfoStateEntity> = kinds.map { kind ->
    val found = when (kind) {
        LYRICS -> !stored.lyrics.isNullOrBlank()
        COVERS -> !stored.artworkUrl.isNullOrBlank()
        ARTIST_COVERS -> !stored.artistImageUrl.isNullOrBlank()
        TAGS -> stored.genres.isNotBlank()
        COMMENTS -> hasComments
    }
    SongInfoStateEntity(
        songId = stored.songId,
        kind = kind.name,
        state = when {
            found -> SongInfoStateEntity.FOUND
            kind in unanswered -> SongInfoStateEntity.FAILED
            else -> SongInfoStateEntity.NOT_FOUND
        },
        lastTriedAtEpochMs = nowMs,
        error = "No answer".takeIf { kind in unanswered && !found },
    )
}
