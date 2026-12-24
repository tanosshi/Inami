package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.metadata.isLikelyArtistChannel
import com.tanos.inami.data.metadata.isSpeedVariant
import com.tanos.inami.data.metadata.normalVersionTitle

/**
 * One way to read a song's artist and title. A [guessed] reading takes the artist from the title of a fan upload, so
 * a hit for it has to name that artist and title itself before it is trusted.
 */
internal data class LyricsReading(val artist: String, val track: String, val guessed: Boolean = false)

/**
 * Lyrics catalogs match names exactly, while uploads read "Artist - Title [Original Video] HD" by some fan channel.
 * The names as given always come first; the others are only tried by a source that found nothing for them.
 */
internal object LyricsReadings {

    fun of(artist: String, track: String): List<LyricsReading> {
        val given = LyricsReading(artist, track)
        val channel = artist.trim().replace(CHANNEL_SUFFIX, "").trim()
        val title = withoutPackaging(track)
        val split = split(title)
        val readings = buildList {
            add(given)
            add(LyricsReading(artist.substringBefore(',').trim(), track))
            if (split != null && channel.isLikelyArtistChannel(split.first)) add(LyricsReading(split.first, split.second))
            add(LyricsReading(channel, title))
            if (split != null) {
                add(LyricsReading(split.first, split.second, guessed = true))
                add(LyricsReading(split.second, split.first, guessed = true))
            } else {
                quoted(title)?.let { (name, song) -> add(LyricsReading(name, song, guessed = true)) }
                if (title != track.trim()) {
                    CREDITED_BY.find(title)?.let { add(LyricsReading(it.groupValues[2], it.groupValues[1], guessed = true)) }
                }
            }
        }
        // A slowed or sped up upload is rarely in a catalog; the normal song's lyrics are, and get retimed.
        val all = if (isSpeedVariant(track)) {
            readings.take(2) + readings.map {
                it.copy(artist = if (it.guessed) normalVersionTitle(it.artist) else it.artist, track = normalVersionTitle(it.track))
            }
        } else {
            readings
        }
        return all
            .filterIndexed { index, reading -> index == 0 || (reading.artist.isNotBlank() && reading.track.isNotBlank()) }
            .distinctBy { it.artist.lowercase() to it.track.lowercase() }
            .take(MAX_READINGS)
    }

    private fun withoutPackaging(title: String): String {
        val bare = title.replace(VIDEO_ID, " ").replace(PACKAGING_BRACKET, " ").replace(SPACES, " ").trim()
        val tail = PACKAGING_TAIL.find(bare)?.takeIf { PACKAGING_WORD.containsMatchIn(it.value) }
        val stripped = if (tail != null) bare.removeRange(tail.range) else bare
        return stripped.trim().trimEnd('-', '–', '—', '|', ':', ',').trim().ifBlank { title.trim() }
    }

    private fun split(title: String): Pair<String, String>? {
        val parts = title.split(DASH, limit = 2).map(String::trim)
        if (parts.size < 2 || parts.any(String::isBlank) || TrackMatching.isVersionSuffix(parts[1])) return null
        return parts[0] to parts[1]
    }

    private fun quoted(title: String): Pair<String, String>? {
        val match = QUOTED.find(title) ?: return null
        return match.groupValues[1].trim() to (match.groupValues[2].trim() + " " + match.groupValues[3].trim()).trim()
    }

    private const val MAX_READINGS = 6
    private val SPACES = Regex("""\s{2,}""")
    private val DASH = Regex("""\s[-–—]{1,2}\s""")
    private val CHANNEL_SUFFIX = Regex("""\s*-\s*Topic$|VEVO$""", RegexOption.IGNORE_CASE)
    private val QUOTED = Regex("""^(.+?)\s+["“‘'](.{2,}?)["”’'](?=\s|$)(.*)$""")
    private val CREDITED_BY = Regex("""^(.+)\s+by\s+(.+)$""", RegexOption.IGNORE_CASE)

    // "[NuPFPLHYVpE]", the id yt-dlp puts at the end of a file name.
    private val VIDEO_ID = Regex("""\s\[(?=[^\]]*[A-Z0-9_-])[A-Za-z0-9_-]{11}]$""")
    private val PACKAGING_BRACKET = Regex(
        """[(\[{【][^)\]}】]*\b(official|video|audio|lyrics?|visuali[sz]er|m/?v|hd|hq|4k|explicit)\b[^)\]}】]*[)\]}】]""",
        RegexOption.IGNORE_CASE,
    )
    private val PACKAGING_TAIL = Regex(
        """(?:[\s|:,.–—-]+(?:official|original|music|with|video|audio|lyrics?|visuali[sz]er|m/?v|hd|hq|4k)[.!]*)+$""",
        RegexOption.IGNORE_CASE,
    )
    private val PACKAGING_WORD = Regex("""\b(official|lyrics?|visuali[sz]er|m/?v|hd|hq|4k|music\s+video)\b""", RegexOption.IGNORE_CASE)
}
