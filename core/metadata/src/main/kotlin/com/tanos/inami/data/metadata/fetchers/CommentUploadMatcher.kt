package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.network.comments.OnlineCommentCandidate

/**
 * Whether an upload found by search is the wanted song. Songs by different artists often share a title, so the artist
 * must be named by the uploader or the upload title, and the title may not add words of its own.
 */
internal class CommentUploadMatcher(artist: String, title: String) {
    private val artists = (ArtistCredit.split(artist) + artist).map { it.nameWords() }.filter { it.isNotEmpty() }.distinct()
    private val artistWords = artists.flatten().toSet()
    private val wantedTitle = title.titleWords().let { words ->
        // Titles taken from an upload can still open with "Artist - ".
        val prefix = artists.firstOrNull { " - " in TrackMatching.normalize(title) && words.take(it.size) == it }
        words.drop(prefix?.size ?: 0).ifEmpty { words }
    }

    fun matches(candidate: OnlineCommentCandidate): Boolean {
        if (artists.isEmpty() || wantedTitle.isEmpty()) return false
        val upload = candidate.title.titleWords()
        val uploader = candidate.uploader.replace(VEVO_SUFFIX, "").nameWords()

        val namedByUploader = artists.any { uploader.isChannelOf(it) }
        if (!namedByUploader && artists.none { candidate.title.words().containsPhrase(it) }) return false

        val remaining = upload.toMutableList()
        if (!wantedTitle.all(remaining::remove)) return false
        val latinTitle = wantedTitle.isLatin()
        return remaining.all { it in artistWords || it in JOINING_WORDS || it.isLatin() != latinTitle }
    }

    /** Equal apart from spacing, or followed only by the same name in another script ("Kenshi Yonezu 米津玄師"). */
    private fun List<String>.isChannelOf(name: List<String>): Boolean {
        if (isEmpty()) return false
        if (joinToString("") == name.joinToString("")) return true
        if (!containsPhrase(name)) return false
        val latinName = name.isLatin()
        return (this - name.toSet()).all { it.isLatin() != latinName }
    }

    private fun List<String>.containsPhrase(phrase: List<String>): Boolean =
        windowed(phrase.size).any { it == phrase }

    private fun List<String>.isLatin(): Boolean = all { it.isLatin() }

    private fun String.isLatin(): Boolean = all { it.code < 0x250 }

    private fun String.nameWords(): List<String> = words().let { all -> all.filterNot { it in CHANNEL_WORDS }.ifEmpty { all } }

    private fun String.titleWords(): List<String> {
        val stripped = TrackMatching.normalize(this).replace(REMASTER, " ").replace(DECORATIONS, " ").replace(GUESTS, " ").words()
        return stripped.ifEmpty { words() }
    }

    private fun String.words(): List<String> =
        TrackMatching.normalize(this).replace("'", "").split(NON_WORD).filter(String::isNotEmpty)

    private companion object {
        val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
        val VEVO_SUFFIX = Regex("VEVO$")
        val REMASTER = Regex("\\b(\\d{4}\\s+)?(digital\\s+)?remaster(ed)?\\b(\\s+(version|\\d{4}))?")
        val DECORATIONS = Regex(
            "\\b(official|music\\s+video|lyrics?(\\s+video)?|video|audio|visuali[sz]er|explicit|mv|m/v|hd|hq|4k)\\b",
        )

        /** Guest credits, up to the dash or bracket that ends them ("A ft. B - Title" keeps the title). */
        val GUESTS = Regex("[(\\[]\\s*with\\s[^)\\]]*|\\b(feat|ft|featuring)\\b\\.?\\s((?!\\s-\\s)[^()\\[\\]])*")
        val CHANNEL_WORDS = setOf("official", "topic", "vevo", "channel", "music")
        val JOINING_WORDS = setOf("by", "and", "x")
    }
}
