package com.tanos.inami.feature.library.browse

import com.tanos.inami.model.LibraryDisplaySettings
import com.tanos.inami.model.ReleaseYears
import com.tanos.inami.model.Song
import com.tanos.inami.model.SortOrder

enum class LibrarySortField(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM("Album"),
    DATE_ADDED("Date added"),
    LAST_PLAYED("Last played"),
    MOST_PLAYED("Most played"),
    YEAR("Year"),
    DURATION("Duration"),
    TRACK_NUMBER("Track number"),
    FILE_SIZE("File size"),
    SHUFFLED("Shuffled"),
    USUALLY_PLAYED_NOW("Usually played now"),
    SKIP_RATE("Skip rate"),
    ;

    val hasDirection: Boolean get() = this != SHUFFLED && this != USUALLY_PLAYED_NOW
}

enum class LibrarySortDirection {
    ASCENDING,
    DESCENDING,
}

enum class LibraryFilterMode {
    OR,
    AND,
}

enum class LibraryFilterOption(val label: String) {
    LIKED("Liked"),
    DOWNLOADED("Downloaded"),
    NEVER_PLAYED("Never played"),
    ADDED_TODAY("Added today"),
    ADDED_THIS_WEEK("Added this week"),
    DUPLICATES("Duplicates"),
    PLAYED_THIS_WEEK("Played this week"),
    ON_REPEAT("On repeat"),
    LATE_NIGHT("Late night"),
    TEN_PLUS_PLAYS("10+ plays"),
    OVER_A_MONTH_AGO("Over a month ago"),
}

enum class FavouriteSort(val label: String, private val order: SortOrder) {
    TITLE("Title", SortOrder.TITLE_ASC),
    ARTIST("Artist", SortOrder.ARTIST_ASC),
    ALBUM("Album", SortOrder.ALBUM_ASC),
    DATE_ADDED("Date added", SortOrder.DATE_ADDED_DESC),
    LAST_PLAYED("Last played", SortOrder.LAST_PLAYED_DESC),
    MOST_PLAYED("Most played", SortOrder.PLAY_COUNT_DESC),
    ;

    fun toSortOrder(): SortOrder = order
}

data class LibrarySortFilterState(
    val field: LibrarySortField = LibrarySortField.TITLE,
    val direction: LibrarySortDirection = LibrarySortDirection.ASCENDING,
    val filters: Set<LibraryFilterOption> = emptySet(),
    val filterMode: LibraryFilterMode = LibraryFilterMode.AND,
    val pinAutoPlaylists: Boolean = false,
    val releaseYears: ReleaseYears = ReleaseYears(),
) {
    val hasFilter: Boolean get() = filters.isNotEmpty() || !releaseYears.isEmpty

    fun withoutFilters(): LibrarySortFilterState = copy(filters = emptySet(), releaseYears = ReleaseYears())

    fun toSortOrder(): SortOrder = when (field) {
        LibrarySortField.TITLE -> direction.choose(SortOrder.TITLE_ASC, SortOrder.TITLE_DESC)
        LibrarySortField.ARTIST -> direction.choose(SortOrder.ARTIST_ASC, SortOrder.ARTIST_DESC)
        LibrarySortField.ALBUM -> direction.choose(SortOrder.ALBUM_ASC, SortOrder.ALBUM_DESC)
        LibrarySortField.DATE_ADDED -> direction.choose(SortOrder.DATE_ADDED_ASC, SortOrder.DATE_ADDED_DESC)
        LibrarySortField.LAST_PLAYED -> direction.choose(SortOrder.LAST_PLAYED_ASC, SortOrder.LAST_PLAYED_DESC)
        LibrarySortField.MOST_PLAYED -> direction.choose(SortOrder.PLAY_COUNT_ASC, SortOrder.PLAY_COUNT_DESC)
        LibrarySortField.YEAR -> direction.choose(SortOrder.YEAR_ASC, SortOrder.YEAR_DESC)
        LibrarySortField.DURATION -> direction.choose(SortOrder.DURATION_ASC, SortOrder.DURATION_DESC)
        LibrarySortField.TRACK_NUMBER -> direction.choose(SortOrder.TRACK_NUMBER_ASC, SortOrder.TRACK_NUMBER_DESC)
        LibrarySortField.FILE_SIZE -> direction.choose(SortOrder.FILE_SIZE_ASC, SortOrder.FILE_SIZE_DESC)
        LibrarySortField.SHUFFLED -> SortOrder.SHUFFLED
        LibrarySortField.USUALLY_PLAYED_NOW -> SortOrder.USUALLY_PLAYED_NOW
        LibrarySortField.SKIP_RATE -> direction.choose(SortOrder.SKIP_RATE_ASC, SortOrder.SKIP_RATE_DESC)
    }
}

internal fun LibraryDisplaySettings.playlistSortFilter(filters: LibrarySortFilterState): LibrarySortFilterState = filters.copy(
    field = LibrarySortField.entries.firstOrNull { it.name == playlistsSort } ?: LibrarySortField.TITLE,
    direction = if (playlistsSortDescending) LibrarySortDirection.DESCENDING else LibrarySortDirection.ASCENDING,
    pinAutoPlaylists = pinAutoPlaylists,
)

fun LibrarySortFilterState.withDateAddedSortPreset(): LibrarySortFilterState = copy(
    field = LibrarySortField.DATE_ADDED,
    direction = LibrarySortDirection.DESCENDING,
)

fun LibrarySortFilterState.hasActiveSortOrFilter(): Boolean =
    hasFilter ||
        field != LibrarySortField.TITLE &&
        field != LibrarySortField.ARTIST &&
        field != LibrarySortField.ALBUM

private fun LibrarySortDirection.choose(ascending: SortOrder, descending: SortOrder): SortOrder =
    if (this == LibrarySortDirection.ASCENDING) ascending else descending

fun filterLibrarySongs(
    songs: List<Song>,
    state: LibrarySortFilterState,
    favoriteIds: Set<Long>,
    playedIds: Set<Long>,
    nowEpochSeconds: Long,
): List<Song> {
    if (state.filters.isEmpty()) return songs
    val duplicateKeys = if (LibraryFilterOption.DUPLICATES in state.filters) {
        songs.groupingBy(Song::duplicateKey).eachCount().filterValues { it > 1 }.keys
    } else {
        emptySet()
    }
    val startOfToday = nowEpochSeconds - nowEpochSeconds.mod(86_400L)
    val startOfWeek = startOfToday - 6 * 86_400L

    return songs.filter { song ->
        state.filters.matches(state.filterMode) { filter ->
            when (filter) {
                LibraryFilterOption.LIKED -> song.id in favoriteIds
                LibraryFilterOption.DOWNLOADED -> song.sourceUri.isNotBlank()
                LibraryFilterOption.NEVER_PLAYED -> song.id !in playedIds
                LibraryFilterOption.ADDED_TODAY -> song.dateAddedSec >= startOfToday
                LibraryFilterOption.ADDED_THIS_WEEK -> song.dateAddedSec >= startOfWeek
                LibraryFilterOption.DUPLICATES -> song.duplicateKey() in duplicateKeys
                LibraryFilterOption.PLAYED_THIS_WEEK,
                LibraryFilterOption.ON_REPEAT,
                LibraryFilterOption.LATE_NIGHT,
                LibraryFilterOption.TEN_PLUS_PLAYS,
                LibraryFilterOption.OVER_A_MONTH_AGO,
                -> true
            }
        }
    }
}

internal inline fun <T> Iterable<T>.matches(
    mode: LibraryFilterMode,
    predicate: (T) -> Boolean,
): Boolean = when (mode) {
    LibraryFilterMode.OR -> any(predicate)
    LibraryFilterMode.AND -> all(predicate)
}

private fun Song.duplicateKey(): String =
    listOf(title, artist, album)
        .joinToString("\u0000") { it.trim().lowercase() }
