package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MetadataEnricherOptionCategoryTest {
    @Test
    fun `every metadata option maps to its specific category`() {
        val grouped = MetadataEnricherOption.entries.groupBy(MetadataEnricherOption::providerCategory)

        assertEquals(
            setOf(
                MetadataEnricherOption.LYRICS_LRCLIB,
                MetadataEnricherOption.LYRICS_NETEASE,
                MetadataEnricherOption.LYRICS_VOCADB,
                MetadataEnricherOption.LYRICS_QQ,
                MetadataEnricherOption.LYRICS_MUSIXMATCH,
                MetadataEnricherOption.LYRICS_KUGOU,
                MetadataEnricherOption.LYRICS_GENIUS,
                MetadataEnricherOption.LYRICS_LRC_RED,
                MetadataEnricherOption.LYRICS_BETTER_LYRICS,
                MetadataEnricherOption.LYRICS_LYRICS_PLUS,
                MetadataEnricherOption.LYRICS_APPLE_MUSIC,
                MetadataEnricherOption.LYRICS_UNISON,
            ),
            grouped.getValue(CustomProviderCategory.LYRICS).toSet(),
        )
        assertEquals(
            setOf(
                MetadataEnricherOption.COVERS_ITUNES,
                MetadataEnricherOption.COVERS_BANDCAMP,
                MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE,
                MetadataEnricherOption.COVERS_DEEZER,
            ),
            grouped.getValue(CustomProviderCategory.COVERS).toSet(),
        )
        assertEquals(
            setOf(
                MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA,
                MetadataEnricherOption.ARTIST_IMAGES_DEEZER,
                MetadataEnricherOption.ARTIST_IMAGES_TUMBLR,
            ),
            grouped.getValue(CustomProviderCategory.ARTIST_COVERS).toSet(),
        )
        assertEquals(
            setOf(
                MetadataEnricherOption.TAGS_ITUNES,
                MetadataEnricherOption.TAGS_LAST_FM,
                MetadataEnricherOption.TAGS_MUSICBRAINZ,
                MetadataEnricherOption.TAGS_DISCOGS,
            ),
            grouped.getValue(CustomProviderCategory.TAGS).toSet(),
        )
        assertEquals(
            setOf(
                MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC,
                MetadataEnricherOption.COMMENTS_SOUNDCLOUD,
                MetadataEnricherOption.COMMENTS_LAST_FM,
            ),
            grouped.getValue(CustomProviderCategory.COMMENTS).toSet(),
        )
    }
}
