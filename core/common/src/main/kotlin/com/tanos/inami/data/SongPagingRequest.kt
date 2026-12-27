package com.tanos.inami.data

import com.tanos.inami.model.ReleaseYears
import com.tanos.inami.model.SortOrder
import kotlin.time.Clock

enum class SongLibraryFilter {
    LIKED,
    DOWNLOADED,
    NEVER_PLAYED,
    ADDED_TODAY,
    ADDED_THIS_WEEK,
    DUPLICATES,
}

data class SongPagingRequest(
    val sortOrder: SortOrder = SortOrder.TITLE_ASC,
    val filters: Set<SongLibraryFilter> = emptySet(),
    val matchAllFilters: Boolean = true,
    val favoriteSongIds: Set<Long> = emptySet(),
    val excludeUnknownArtist: Boolean = false,
    val nowEpochSeconds: Long = currentEpochSeconds(),
    val utcOffsetSeconds: Int = 0,
    val skipAware: Boolean = false,
    val shuffleSeed: Long = nowEpochSeconds,
    val query: String? = null,
    val albumId: Long? = null,
    val artistId: Long? = null,
    val genreId: Long? = null,
    val folderId: Long? = null,
    /** Always applies on top of [filters], whatever [matchAllFilters] says. */
    val releaseYears: ReleaseYears = ReleaseYears(),
)

private fun currentEpochSeconds(): Long = Clock.System.now().epochSeconds
