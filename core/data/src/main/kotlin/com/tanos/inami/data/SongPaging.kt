package com.tanos.inami.data

import androidx.room.RoomRawQuery
import com.tanos.inami.database.ListeningHabitsSql
import com.tanos.inami.database.roomRawQuery
import com.tanos.inami.model.SortOrder
import com.tanos.inami.model.excludeUnknownArtistSql

/**
 * The SQL behind one song screen, shared by every local backend so Tracks, Favourites, album, artist,
 * genre, folder and search screens all filter and sort inside SQLite. User text is always bound, never
 * inlined. [folderUri] limits the result to songs directly inside that folder (it ends with "/");
 * [limit] bounds a play queue built from the same request.
 */
fun SongPagingRequest.toSqlQuery(folderUri: String? = null, limit: Int? = null, songIds: Collection<Long>? = null): RoomRawQuery {
    val arguments = mutableListOf<Any?>()
    val conditions = buildList {
        add("songs.isDeleted = 0")
        add("songs.isUnavailable = 0")
        if (excludeUnknownArtist) add(excludeUnknownArtistSql("songs.artist"))
        albumId?.let { add("songs.albumId = ?"); arguments += it }
        artistId?.let { add("songs.artistId = ?"); arguments += it }
        genreId?.let {
            add("EXISTS (SELECT 1 FROM song_genres in_genre WHERE in_genre.songId = songs.id AND in_genre.genreId = ?)")
            arguments += it
        }
        folderUri?.let {
            add("$FOLDER_OF_SONG = ?")
            arguments += it
        }
        // Inlined like the Liked filter: numbers only, and no bound-parameter limit for large folders.
        songIds?.let { ids -> add(if (ids.isEmpty()) "0" else ids.joinToString(prefix = "songs.id IN (", postfix = ")")) }
        query?.trim()?.takeIf(String::isNotEmpty)?.let { text ->
            val pattern = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
            add("(songs.title LIKE ? ESCAPE '\\' OR songs.artist LIKE ? ESCAPE '\\' OR songs.album LIKE ? ESCAPE '\\')")
            repeat(3) { arguments += pattern }
        }

        val selectedFilters = filters.map { filter ->
            when (filter) {
                SongLibraryFilter.LIKED -> favoriteSongIds
                    .takeIf(Set<Long>::isNotEmpty)
                    ?.joinToString(prefix = "songs.id IN (", postfix = ")")
                    ?: "0"
                SongLibraryFilter.DOWNLOADED -> "songs.mediaUri <> '' AND songs.mediaUri NOT LIKE 'inami-stream:%'"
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
        releaseYears.sql("songs.year")?.let(::add)
    }
    limit?.let { require(it > 0); arguments += it }

    return roomRawQuery(
        """
        SELECT songs.id, songs.title, songs.artist, songs.album, songs.durationMs, songs.artworkUri,
               songs.mediaUri, songs.year, songs.trackNumber, songs.sizeBytes, songs.dateAddedSec,
               (SELECT COUNT(*) FROM play_events plays
                WHERE plays.songId = songs.id AND plays.completed = 1) AS playCount,
               (SELECT MAX(playedAtSec) FROM play_events last_play
                WHERE last_play.songId = songs.id AND last_play.completed = 1) AS lastPlayedSec
        FROM songs
        WHERE ${conditions.joinToString(" AND ")}
        ORDER BY ${orderByClause()}
        """.trimIndent() + if (limit != null) "\nLIMIT ?" else "",
        arguments,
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
    SortOrder.YEAR_ASC -> "(songs.year <= 0) ASC, songs.year ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.DURATION_ASC -> "songs.durationMs ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.DURATION_DESC -> "songs.durationMs DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.TRACK_NUMBER_ASC -> "songs.trackNumber ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.TRACK_NUMBER_DESC -> "songs.trackNumber DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.FILE_SIZE_ASC -> "songs.sizeBytes ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.FILE_SIZE_DESC -> "songs.sizeBytes DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.PLAY_COUNT_ASC -> if (skipAware) {
        "${ListeningHabitsSql.skipAwarePlayCount("songs.id")} ASC, playCount ASC, songs.sortTitle ASC, songs.id ASC"
    } else {
        "playCount ASC, songs.sortTitle ASC, songs.id ASC"
    }
    SortOrder.PLAY_COUNT_DESC -> if (skipAware) {
        "${ListeningHabitsSql.skipAwarePlayCount("songs.id")} DESC, playCount DESC, songs.sortTitle ASC, songs.id ASC"
    } else {
        "playCount DESC, songs.sortTitle ASC, songs.id ASC"
    }
    SortOrder.LAST_PLAYED_ASC -> "lastPlayedSec ASC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.LAST_PLAYED_DESC -> "lastPlayedSec DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.SHUFFLED ->
        "((songs.id * 1103515245 + ${shuffleSeed and Int.MAX_VALUE.toLong()}) & 2147483647) ASC, songs.id ASC"
    SortOrder.USUALLY_PLAYED_NOW -> {
        val moment = ListeningHabitsSql.Moment.fixed(nowEpochSeconds, utcOffsetSeconds)
        "${ListeningHabitsSql.timeAffinity("songs.id", moment, skipAware)} DESC, playCount DESC, songs.sortTitle ASC, songs.id ASC"
    }
    SortOrder.SKIP_RATE_ASC ->
        "${ListeningHabitsSql.orderBySkipRate("songs.id", ascending = true)}, playCount DESC, songs.sortTitle ASC, songs.id ASC"
    SortOrder.SKIP_RATE_DESC ->
        "${ListeningHabitsSql.orderBySkipRate("songs.id", ascending = false)}, playCount DESC, songs.sortTitle ASC, songs.id ASC"
}

/**
 * A song's folder URI, including the trailing "/": everything up to the last slash. Works on encoded
 * `file:` URIs, where the encoded file name no longer matches the stored display name.
 */
internal const val FOLDER_OF_SONG = "rtrim(songs.mediaUri, replace(songs.mediaUri, '/', ''))"

private const val SECONDS_PER_DAY = 86_400L
private const val SIX_DAYS_SECONDS = 6L * SECONDS_PER_DAY
