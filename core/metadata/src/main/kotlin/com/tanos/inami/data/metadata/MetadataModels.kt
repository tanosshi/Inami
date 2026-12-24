package com.tanos.inami.data.metadata

import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.CommentProvider
import com.tanos.inami.model.CustomProviderCategory
import kotlinx.serialization.Serializable

@Serializable
data class MetadataInput(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long? = null,
    val sourceUrl: String? = null,
)

data class CoverMatch(
    val artist: String,
    val title: String,
    val album: String?,
    val artworkUrl: String?,
    val durationMs: Long,
    val displayTitle: String? = null,
)

data class MetadataResult(
    val title: String?,
    val artist: String?,
    val album: String?,
    val artworkUrl: String?,
    val lyrics: String?,
    val releaseDate: String?,
    val genres: List<String>,
    val artistMbid: String?,
    val artistCountry: String?,
    val sources: List<String>,
    val notes: List<String>,
    val listeners: Long? = null,
    val popularity: Double? = null,
    val trackSmallInfo: String? = null,
    val trackBigInfo: String? = null,
    val artistImageUrl: String? = null,
    val artistImageSource: String? = null,
    val wikidataId: String? = null,
    val tumblrUrl: String? = null,
    val bandcampUrl: String? = null,
    val comments: List<EnrichedComment> = emptyList(),
    val commentsFetchCompleted: Boolean = comments.isNotEmpty(),
    val commentGroups: Map<CommentProvider, List<EnrichedComment>> = emptyMap(),
    val normalTrackDurationMs: Long? = null,
    /** Kinds that are still missing because a source couldn't be reached, not because it had nothing. */
    val unanswered: Set<CustomProviderCategory> = emptySet(),
    /** Sources that refused for now; asking again a little later can work. */
    val busySources: Set<String> = emptySet(),
    val sourceAttempts: List<MetadataSourceAttempt> = emptyList(),
)

data class MetadataSourceAttempt(
    val service: String,
    val worked: Boolean,
    val detail: String,
)

data class MetadataDiff(
    val field: String,
    val input: String,
    val output: String,
    val changed: Boolean
)

fun MetadataResult.diffFrom(input: MetadataInput): List<MetadataDiff> {
    return listOf(
        MetadataDiff("Title", input.title, title.orEmpty(), !input.title.sameAs(title)),
        MetadataDiff("Artist", input.artist, artist.orEmpty(), !input.artist.sameAs(artist)),
        MetadataDiff("Album", input.album, album.orEmpty(), !input.album.sameAs(album)),
        MetadataDiff("Release date", "", releaseDate.orEmpty(), !releaseDate.isNullOrBlank()),
        MetadataDiff("Genres", "", genres.joinToString(", "), genres.isNotEmpty()),
        MetadataDiff("Artist MBID", "", artistMbid.orEmpty(), !artistMbid.isNullOrBlank()),
        MetadataDiff("Artist country", "", artistCountry.orEmpty(), !artistCountry.isNullOrBlank()),
        MetadataDiff("Artwork", "", artworkUrl.orEmpty(), !artworkUrl.isNullOrBlank()),
        MetadataDiff("Lyrics", "", lyrics?.lineSequence()?.take(4)?.joinToString("\n").orEmpty(), !lyrics.isNullOrBlank()),
        MetadataDiff("Listeners", "", listeners?.toString().orEmpty(), listeners != null),
        MetadataDiff("Popularity", "", popularity?.let { "%.1f".format(it) }.orEmpty(), popularity != null),
        MetadataDiff("Artist image", "", artistImageUrl.orEmpty(), !artistImageUrl.isNullOrBlank()),
        MetadataDiff("Wikidata ID", "", wikidataId.orEmpty(), !wikidataId.isNullOrBlank()),
        MetadataDiff("Tumblr URL", "", tumblrUrl.orEmpty(), !tumblrUrl.isNullOrBlank()),
        MetadataDiff("Bandcamp URL", "", bandcampUrl.orEmpty(), !bandcampUrl.isNullOrBlank()),
        MetadataDiff("Comments", "", comments.size.toString(), comments.isNotEmpty()),
        MetadataDiff(
            "Normal track duration",
            "",
            normalTrackDurationMs?.toString().orEmpty(),
            normalTrackDurationMs != null,
        ),
    )
}

private fun String.sameAs(other: String?): Boolean {
    return trim().equals(other?.trim().orEmpty(), ignoreCase = true)
}
