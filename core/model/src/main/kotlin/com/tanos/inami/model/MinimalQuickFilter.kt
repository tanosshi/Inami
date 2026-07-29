package com.tanos.inami.model

private val releaseSuffix = Regex(
    pattern = """\s*[-–—]\s*(?:EP|Single|Deluxe(?:\s+Edition)?|Expanded(?:\s+Edition)?|Remaster(?:ed)?(?:\s+\d{4})?)\s*$""",
    option = RegexOption.IGNORE_CASE,
)

fun String.withoutReleaseSuffix(): String {
    val filtered = replace(releaseSuffix, "").trim()
    return filtered.ifEmpty { trim() }
}

fun String.isUnknownArtistName(): Boolean =
    trim().equals("<unknown>", ignoreCase = true)

fun Song.applyMinimalQuickFilter(enabled: Boolean): Song? {
    if (!enabled) return this
    if (artist.isUnknownArtistName()) return null
    return copy(
        title = title.withoutReleaseSuffix(),
        artist = artist.withoutReleaseSuffix(),
        album = album.withoutReleaseSuffix(),
    )
}

fun RemoteTrack.applyMinimalQuickFilter(enabled: Boolean): RemoteTrack? {
    if (!enabled) return this
    if (artist?.isUnknownArtistName() == true) return null
    return copy(
        title = title.withoutReleaseSuffix(),
        artist = artist?.withoutReleaseSuffix(),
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
        title = title.withoutReleaseSuffix(),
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
