package com.tanos.inami.data

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.tanos.inami.model.SortOrder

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
    val nowEpochSeconds: Long = System.currentTimeMillis() / 1_000L,
    val shuffleSeed: Long = nowEpochSeconds,
)

internal fun SongPagingRequest.toSqlQuery(): SupportSQLiteQuery {
    val conditions = buildList {
        add("songs.isDeleted = 0")
        add("songs.isUnavailable = 0")
        if (excludeUnknownArtist) add("TRIM(songs.artist) COLLATE NOCASE <> '<unknown>'")

        val selectedFilters = filters.map { filter ->
            when (filter) {
                SongLibraryFilter.LIKED -> favoriteSongIds
                    .takeIf(Set<Long>::isNotEmpty)
                    ?.joinToString(prefix = "songs.id IN (", postfix = ")")
                    ?: "0"
                SongLibraryFilter.DOWNLOADED -> "songs.mediaUri <> ''"
                SongLibraryFilter.NEVER_PLAYED ->
                    "NOT EXISTS (SELECT 1 FROM play_events never_played " +
                        "WHERE never_played.songId = songs.id AND never_played.completed = 1)"
                SongLibraryFilter.ADDED_TODAY -> "songs.dateAddedSec >= ${startOfToday()}"
                SongLibraryFilter.ADDED_THIS_WEEK -> "songs.dateAddedSec >= ${startOfToday() - SIX_DAYS_SECONDS}"
                SongLibraryFilter.DUPLICATES ->
                    "EXISTS (SELECT 1 FROM songs duplicate " +
                        "WHERE duplicate.id <> songs.id " +
                        "AND duplicate.isDeleted = 0 AND duplicate.isUnavailable = 0 " +
                        "AND LOWER(TRIM(duplicate.title)) = LOWER(TRIM(songs.title)) " +
                        "AND LOWER(TRIM(duplicate.artist)) = LOWER(TRIM(songs.artist)) " +
                        "AND LOWER(TRIM(duplicate.album)) = LOWER(TRIM(songs.album)))"
            }
        }
        if (selectedFilters.isNotEmpty()) {
            add(selectedFilters.joinToString(
                separator = if (matchAllFilters) " AND " else " OR ",
                prefix = "(",
                postfix = ")",
            ))
        }
    }

    return SimpleSQLiteQuery(
        """
        SELECT songs.id, songs.title, songs.artist, songs.album, songs.durationMs, songs.artworkUri,
               songs.year, songs.trackNumber, songs.sizeBytes, songs.dateAddedSec,
               (SELECT COUNT(*) FROM play_events plays
                WHERE plays.songId = songs.id AND plays.completed = 1) AS playCount,
               (SELECT MAX(playedAtSec) FROM play_events last_play
                WHERE last_play.songId = songs.id AND last_play.completed = 1) AS lastPlayedSec
        FROM songs
        WHERE ${conditions.joinToString(" AND ")}
        ORDER BY ${orderByClause()}
        """.trimIndent(),
    )
}

private fun SongPagingRequest.startOfToday(): Long =
    nowEpochSeconds - nowEpochSeconds.mod(SECONDS_PER_DAY)

private fun SongPagingRequest.orderByClause(): String = when (sortOrder) {
    SortOrder.TITLE_ASC -> "songs.sortTitle ASC, songs.id ASC"
    SortOrder.TITLE_DESC -> "songs.sortTitle DESC, songs.id DESC"
    SortOrder.ARTIST_ASC -> "songs.artist COLLATE NOCASE ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.ARTIST_DESC -> "songs.artist COLLATE NOCASE DESC, songs.sortTitle DESC, songs.id DESC"
    SortOrder.ALBUM_ASC -> "songs.album COLLATE NOCASE ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.ALBUM_DESC -> "songs.album COLLATE NOCASE DESC, songs.sortTitle DESC, songs.id DESC"
    SortOrder.DATE_ADDED_DESC -> "songs.dateAddedSec DESC, songs.id DESC"
    SortOrder.DATE_ADDED_ASC -> "songs.dateAddedSec ASC, songs.id ASC"
    SortOrder.YEAR_DESC -> "songs.year DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.YEAR_ASC -> "songs.year ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.DURATION_ASC -> "songs.durationMs ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.DURATION_DESC -> "songs.durationMs DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.TRACK_NUMBER_ASC -> "songs.trackNumber ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.TRACK_NUMBER_DESC -> "songs.trackNumber DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.FILE_SIZE_ASC -> "songs.sizeBytes ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.FILE_SIZE_DESC -> "songs.sizeBytes DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.PLAY_COUNT_ASC -> "playCount ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.PLAY_COUNT_DESC -> "playCount DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.LAST_PLAYED_ASC -> "lastPlayedSec ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.LAST_PLAYED_DESC -> "lastPlayedSec DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.SHUFFLED ->
        "((songs.id * 1103515245 + ${shuffleSeed and Int.MAX_VALUE.toLong()}) & 2147483647) ASC, songs.id ASC"
}

private const val SECONDS_PER_DAY = 86_400L
private const val SIX_DAYS_SECONDS = 6L * SECONDS_PER_DAY
