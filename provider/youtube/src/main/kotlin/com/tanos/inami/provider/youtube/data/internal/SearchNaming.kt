package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.internal.SoulseekTrackInfo
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource

internal object SearchNaming {

    private const val COVER_LOOKUP_MAX_DURATION_MS = 15 * 60_000L

    fun lookupInfo(track: RemoteTrack): SoulseekTrackInfo? {
        if (track.backend == StreamSource.SOULSEEK || track.durationMs > COVER_LOOKUP_MAX_DURATION_MS) return null
        val lead = track.artist?.let(ArtistCredit::primary)
            ?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
            ?: return null
        return SoulseekTrackInfo(artist = lead, title = track.title, album = track.album)
    }

    // Packaging brackets drop; version brackets stay, so "Cupid (Twin Version)" and "Cupid" get separate answers.
    fun keyOf(info: SoulseekTrackInfo): String? {
        val artist = info.artist?.takeIf { it.isNotBlank() } ?: return null
        val versions = TrackMatching.variantsOf(info.title).sorted().joinToString(",")
        val title = keyWords(withoutPackaging(info.title)).ifEmpty { keyWords(info.title) }
        return keyWords(artist) + "|" + title + "|" + versions
    }

    fun withoutPackaging(title: String): String = PACKAGING_BRACKET.replace(title, " ")

    private fun keyWords(text: String): String = text.lowercase().replace(NON_WORD, " ").trim()

    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val PACKAGING_BRACKET = Regex(
        "[(\\[{【][^)\\]}】]*\\b(official|video|audio|lyrics?|m/?v|visuali[sz]er|hd|4k|hq|1080p|high quality|subs?|subtitles?|subbed)\\b[^)\\]}】]*[)\\]}】]",
        RegexOption.IGNORE_CASE,
    )

    fun withCover(track: RemoteTrack, covers: Map<String, CoverMatch>): RemoteTrack {
        if (covers.isEmpty()) return track
        val match = lookupInfo(track)?.let(::keyOf)?.let(covers::get) ?: return track
        val artwork = match.artworkUrl ?: return track
        val named = namedBy(track, match)
        if (artwork == track.thumbnailUrl && named === track) return track
        return named.copy(thumbnailUrl = artwork, album = track.album ?: match.album)
    }

    fun namedBy(track: RemoteTrack, match: CoverMatch): RemoteTrack {
        if (match.title.isBlank() || match.artist.isBlank()) return track
        val title = match.displayTitle ?: match.title
        if (track.youtubeInfo?.resultType == "song" && TypedCatalog.sameReading(track.title, title)) return track
        val sameTitle = track.title.equals(title, ignoreCase = true)
        val sameArtist = track.artist.orEmpty().equals(match.artist, ignoreCase = true)
        if (sameTitle && sameArtist) return track
        return track.copy(title = title, artist = match.artist, namedByCatalog = true)
    }
}
