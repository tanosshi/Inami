package com.tanos.inami.data.migration

data class ForeignTrack(
    val title: String?,
    val artist: String? = null,
    val album: String? = null,
    val location: String? = null,
    val videoId: String? = null,
)

data class ForeignPlaylist(val name: String, val tracks: List<ForeignTrack>)

enum class ForeignFormat(val label: String) {
    M3U("M3U playlist"),
    PLS("PLS playlist"),
    XSPF("XSPF playlist"),
    WPL("Windows Media playlist"),
    ASX("ASX playlist"),
    ITUNES_XML("Apple Music library"),
    CSV("Spreadsheet export"),
    APPLE_TEXT("Apple Music playlist"),
    SPOTIFY_JSON("Spotify account data"),
    TAKEOUT("Google Takeout"),
    TEXT("Song list"),
}

data class ForeignParseResult(val format: ForeignFormat?, val playlists: List<ForeignPlaylist>) {
    val trackCount: Int get() = playlists.sumOf { it.tracks.size }
}

/** Writes the playlist as extended M3U so the regular playlist importer can match it against the library. */
fun ForeignPlaylist.toM3u(): String = buildString {
    appendLine("#EXTM3U")
    tracks.forEach { track ->
        val artist = track.artist.clean()
        val title = track.title.clean()
        val display = listOfNotNull(artist, title).joinToString(" - ")
        if (display.isNotEmpty()) appendLine("#EXTINF:-1,$display")
        val location = track.location.clean()
        val line = location ?: buildString {
            append(display.ifEmpty { "Unknown" }.replace('/', ' ').replace('\\', ' '))
            track.videoId?.let { append(" [").append(it).append(']') }
        }
        appendLine(if (line.startsWith('#')) "./$line" else line)
    }
}

private fun String?.clean(): String? =
    this?.replace('\r', ' ')?.replace('\n', ' ')?.trim()?.takeIf(String::isNotEmpty)

internal val youTubeVideoId = Regex("^[A-Za-z0-9_-]{11}$")
