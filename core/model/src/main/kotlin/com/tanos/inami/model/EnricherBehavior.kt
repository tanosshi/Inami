package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class EnrichmentContext(val label: String, val description: String) {
    STREAMING("Songs you stream", "Clean titles, artists and covers when an online song starts playing"),
    SEARCH("Online search", "Find covers and clean names for online search results"),
    ARTIST_PAGES("Artist pages", "Clean the online songs listed on an artist's page"),
    PLAYLISTS("Online playlists", "Match and tidy songs in imported and online playlists"),
    DOWNLOADS("Downloads", "Tag songs you download with artwork and details"),
    LAST_FM("Last.fm", "Find covers and artist photos Last.fm leaves blank"),
    LYRICS("Lyrics", "Look up lyrics for songs without them, and upgrade plain lyrics to synced ones"),
}

/**
 * Cover sources the user can put in order, best first by default. Custom providers stay together as one entry.
 * Bandcamp guesses a page address from the names, so it comes after the sources that search.
 */
@Serializable
enum class CoverSource(val label: String, val option: MetadataEnricherOption?) {
    ITUNES("iTunes", MetadataEnricherOption.COVERS_ITUNES),
    DEEZER("Deezer", MetadataEnricherOption.COVERS_DEEZER),
    COVER_ART_ARCHIVE("Cover Art Archive", MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE),
    BANDCAMP("Bandcamp", MetadataEnricherOption.COVERS_BANDCAMP),
    CUSTOM("Your custom providers", null),
}

@Serializable
enum class ArtistImageSource(val label: String, val option: MetadataEnricherOption) {
    DEEZER("Deezer", MetadataEnricherOption.ARTIST_IMAGES_DEEZER),
    WIKIMEDIA("Wikimedia", MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA),
}

@Serializable
data class EnricherBehavior(
    val contexts: Set<EnrichmentContext> = EnrichmentContext.entries.toSet(),
    val coverOrder: List<CoverSource> = CoverSource.entries,
    val raceCovers: Boolean = false,
    val artistImageOrder: List<ArtistImageSource> = ArtistImageSource.entries,
    val raceArtistImages: Boolean = false,
) {
    fun allows(context: EnrichmentContext): Boolean = context in contexts

    val orderedCoverSources: List<CoverSource>
        get() = (coverOrder + CoverSource.entries).distinct()

    val orderedArtistImageSources: List<ArtistImageSource>
        get() = (artistImageOrder + ArtistImageSource.entries).distinct()
}
