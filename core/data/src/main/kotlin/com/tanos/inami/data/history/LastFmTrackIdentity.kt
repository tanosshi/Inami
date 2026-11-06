package com.tanos.inami.data.history

import com.tanos.inami.model.ArtistCredit
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

object LastFmTrackIdentity {
    private val whitespace = Regex("\\s+")
    private val separatorSpacing = Regex("\\s*([/&+·])\\s*")
    private val numericEntity = Regex("&#(x?[0-9a-fA-F]+);")
    private val artistSeparator =
        Regex("\\s*(?:,|;|/|&|\\+| x | feat\\.? | ft\\.? | featuring | with )\\s*", RegexOption.IGNORE_CASE)
    private const val VERSION_TAGS =
        "remaster|remastered|radio edit|single version|album version|explicit|clean|mono|stereo|original mix"
    private val bracketedFeature = Regex("\\s*[(\\[](?:feat\\.?|ft\\.?|featuring|with)\\s[^)\\]]*[)\\]]")
    private val bracketedVersionTag = Regex("\\s*[(\\[][^)\\]]*(?:$VERSION_TAGS)[^)\\]]*[)\\]]")
    private val dashedVersionTag = Regex("\\s+-\\s+[^-]*(?:$VERSION_TAGS)[^-]*$")
    private val trailingFeature = Regex("\\s+(?:feat\\.?|ft\\.?|featuring)\\s.*$")
    private val nonAlphanumeric = Regex("[^\\p{L}\\p{N}]+")
    private val validMbid =Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

    fun trackKey(trackMbid: String?, artist: String, title: String): String {
        val mbid = trackMbid?.trim()?.takeIf(validMbid::matches)?.lowercase(Locale.ROOT)
        return mbid?.let { "mbid:$it" } ?: "text:${normalize(artist)}\u001f${normalize(title)}"
    }

    fun artistKey(artistMbid: String?, artist: String): String {
        val mbid = artistMbid?.trim()?.takeIf(validMbid::matches)?.lowercase(Locale.ROOT)
        return mbid?.let { "mbid:$it" } ?: "text:${normalize(artist)}"
    }

    fun eventKey(
        username: String,
        timestampEpochSec: Long,
        artist: String,
        title: String,
        album: String?,
        trackMbid: String?,
    ): String {
        val material = listOf(
            username.trim().lowercase(Locale.ROOT),
            timestampEpochSec.toString(),
            normalize(artist),
            normalize(title),
            normalize(album.orEmpty()),
            trackMbid?.trim()?.lowercase(Locale.ROOT).orEmpty(),
        ).joinToString("\u001f")
        return MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) }
    }

    /**
     * Looser identity for matching scrobbles to library files: only the first credited artist, no featured artists
     * or remaster/edit tags, and no punctuation. Only used when the exact [trackKey] finds nothing.
     */
    /** The first credited artist without punctuation, so "Artist feat. Guest" and "ARTIST" group together. */
    fun primaryArtistKey(artist: String): String? =
        primaryArtist(artist).replace(nonAlphanumeric, "").takeIf(String::isNotEmpty)

    fun looseKey(artist: String, title: String): String? {
        val primaryArtist = primaryArtist(artist)
        val bareTitle = normalize(title)
            .replace(bracketedFeature, "")
            .replace(bracketedVersionTag, "")
            .replace(dashedVersionTag, "")
            .replace(trailingFeature, "")
        val artistPart = primaryArtist.replace(nonAlphanumeric, "")
        val titlePart = bareTitle.replace(nonAlphanumeric, "")
        if (artistPart.isEmpty() || titlePart.isEmpty()) return null
        return "loose:$artistPart\u001f$titlePart"
    }

    fun normalize(value: String): String = canonical(value).lowercase(Locale.ROOT)

    /** Split before lowercasing so same-case "&" and "/" names ("COOL & CREATE", "AC/DC") stay one artist. */
    private fun primaryArtist(artist: String): String =
        ArtistCredit.leadOn(canonical(artist), artistSeparator).lowercase(Locale.ROOT)

    private fun canonical(value: String): String =
        Normalizer.normalize(decodeHtml(value), Normalizer.Form.NFKC)
            .trim()
            .replace(separatorSpacing, " $1 ")
            .replace(whitespace, " ")

    private fun decodeHtml(value: String): String {
        val named = value
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&apos;", "'", ignoreCase = true)
            .replace("&#39;", "'", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
        return numericEntity.replace(named) { match ->
            val token = match.groupValues[1]
            val radix = if (token.startsWith("x", ignoreCase = true)) 16 else 10
            token.removePrefix("x").removePrefix("X").toIntOrNull(radix)?.let(Character::toString) ?: match.value
        }
    }
}
