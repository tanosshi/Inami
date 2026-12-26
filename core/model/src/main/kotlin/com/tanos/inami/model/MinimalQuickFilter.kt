package com.tanos.inami.model

private val releaseSuffix = Regex(
    pattern = """\s*[-–—]\s*(?:EP|Single|Deluxe(?:\s+Edition)?|Expanded(?:\s+Edition)?|Remaster(?:ed)?(?:\s+\d{4})?)\s*$""",
    option = RegexOption.IGNORE_CASE,
)
private val artistTitleSeparator = Regex("\\s+[|\\-–—]\\s+")

/**
 * What an upload adds around a song's title: "(Official Video)", "[Official Lyric Video]", "(Audio)", "(Music Video)",
 * "[MV]", "(Lyrics)". Words that mark another recording, such as "(Live)" or "(Remix)", stay.
 */
private val bracketedUploadLabel = Regex(
    """\s*[(\[【]\s*(?:official\s+)?(?:music\s+|lyrics?\s+|performance\s+)?""" +
        """(?:video|audio|mv|m/v|visuali[sz]er|lyrics?)(?:\s+(?:video|ver\.?|version))?\s*[)\]】]""",
    RegexOption.IGNORE_CASE,
)

private val trailingUploadLabel = Regex(
    """\s*(?:[|\-–—]\s*)?official\s+(?:music\s+|lyrics?\s+)?(?:video|audio|mv|m/v|visuali[sz]er)\s*$""",
    RegexOption.IGNORE_CASE,
)
private val comparisonNoise = Regex("[^\\p{L}\\p{N}]+")
private val comparisonArticles = setOf("a", "an", "the")

fun String.withoutReleaseSuffix(): String {
    val filtered = replace(releaseSuffix, "").trim()
    return filtered.ifEmpty { trim() }
}

fun String.withoutUploadLabels(): String {
    val filtered = replace(bracketedUploadLabel, "").replace(trailingUploadLabel, "").trim()
    return filtered.ifEmpty { trim() }
}

private fun String.cleanTitle(): String = withoutUploadLabels().withoutReleaseSuffix()

/** Every name a missing artist tag was ever stored or shown as; [excludeUnknownArtistSql] is the same rule in SQL. */
private val unknownArtistNames = setOf("<unknown>", "unknown artist")

fun String.isUnknownArtistName(): Boolean = trim().lowercase() in unknownArtistNames

/** SQL condition that keeps the rows whose [column] names a real artist. */
fun excludeUnknownArtistSql(column: String): String =
    "LOWER(TRIM($column)) NOT IN (${unknownArtistNames.joinToString { "'$it'" }})"

private fun String.withoutMatchingArtistPrefix(artist: String?): String {
    val separator = artistTitleSeparator.find(this) ?: return this
    val prefix = substring(0, separator.range.first).trim()
    val remainder = substring(separator.range.last + 1).trim()
    if (prefix.isBlank() || remainder.isBlank() || artist.isNullOrBlank()) return this
    fun comparable(value: String): String = value
        .lowercase()
        .split(comparisonNoise)
        .filter { it.isNotBlank() && it !in comparisonArticles }
        .joinToString(" ")
    return remainder.takeIf { comparable(prefix) == comparable(artist) } ?: this
}

fun Song.applyMinimalQuickFilter(enabled: Boolean): Song? {
    if (!enabled) return this
    if (artist.isUnknownArtistName()) return null
    return copy(
        title = title.cleanTitle().withoutMatchingArtistPrefix(artist),
        artist = artist.withoutReleaseSuffix(),
        album = album.withoutReleaseSuffix(),
    )
}

fun RemoteTrack.applyMinimalQuickFilter(enabled: Boolean): RemoteTrack? {
    if (!enabled) return this
    if (artist?.isUnknownArtistName() == true) return null
    val filteredArtist = artist?.withoutReleaseSuffix()
    val filteredTitle = title.cleanTitle().withoutMatchingArtistPrefix(filteredArtist)
    val filteredAlbum = album?.withoutReleaseSuffix()
    if (filteredTitle == title && filteredArtist == artist && filteredAlbum == album) return this
    return copy(title = filteredTitle, artist = filteredArtist, album = filteredAlbum)
}

fun RecommendationCandidate.applyMinimalQuickFilter(enabled: Boolean): RecommendationCandidate? {
    if (!enabled) return this
    if (artists.any(String::isUnknownArtistName)) return null
    val filteredArtists = artists.map(String::withoutReleaseSuffix)
    return copy(
        title = title.cleanTitle().withoutMatchingArtistPrefix(filteredArtists.firstOrNull()),
        artists = filteredArtists,
        album = album?.withoutReleaseSuffix(),
    )
}

fun RemoteArtist.applyMinimalQuickFilter(enabled: Boolean): RemoteArtist? {
    if (!enabled) return this
    if (name.isUnknownArtistName()) return null
    return copy(name = name.withoutReleaseSuffix())
}

fun SongListItem.applyMinimalQuickFilter(enabled: Boolean): SongListItem? {
    if (!enabled) return this
    if (artist.isUnknownArtistName()) return null
    return copy(
        title = title.cleanTitle().withoutMatchingArtistPrefix(artist),
        artist = artist.withoutReleaseSuffix(),
        album = album.withoutReleaseSuffix(),
    )
}

fun Album.applyMinimalQuickFilter(enabled: Boolean): Album? {
    if (!enabled) return this
    if (artistName.isUnknownArtistName()) return null
    return copy(
        name = name.withoutReleaseSuffix(),
        artistName = artistName.withoutReleaseSuffix(),
    )
}

fun Artist.applyMinimalQuickFilter(enabled: Boolean): Artist? {
    if (!enabled) return this
    if (name.isUnknownArtistName()) return null
    return copy(name = name.withoutReleaseSuffix())
}
