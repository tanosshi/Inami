package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Sell
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption

data class EnricherGroup(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val customProviderCategory: CustomProviderCategory,
    val options: List<Pair<MetadataEnricherOption, String>>,
)

val enricherGroups = listOf(
    EnricherGroup(
        "Lyrics",
        "Download lyrics from the providers you trust.",
        Icons.Filled.Lyrics,
        CustomProviderCategory.LYRICS,
        listOf(
            MetadataEnricherOption.LYRICS_LRCLIB to "LRCLIB",
            MetadataEnricherOption.LYRICS_NETEASE to "NetEase",
            MetadataEnricherOption.LYRICS_VOCADB to "VocaDB",
            MetadataEnricherOption.LYRICS_QQ to "QQ Music",
            MetadataEnricherOption.LYRICS_MUSIXMATCH to "Musixmatch",
            MetadataEnricherOption.LYRICS_KUGOU to "Kugou",
            MetadataEnricherOption.LYRICS_GENIUS to "Genius",
            MetadataEnricherOption.LYRICS_LRC_RED to "lrc.red",
            MetadataEnricherOption.LYRICS_APPLE_MUSIC to "Apple Music",
            MetadataEnricherOption.LYRICS_BETTER_LYRICS to "BetterLyrics",
            MetadataEnricherOption.LYRICS_LYRICS_PLUS to "LyricsPlus",
        ),
    ),
    EnricherGroup(
        "Covers",
        "Find higher-quality album and track artwork.",
        Icons.Filled.Image,
        CustomProviderCategory.COVERS,
        listOf(
            MetadataEnricherOption.COVERS_ITUNES to "iTunes",
            MetadataEnricherOption.COVERS_DEEZER to "Deezer",
            MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE to "Cover Art Archive",
            MetadataEnricherOption.COVERS_BANDCAMP to "Bandcamp",
        ),
    ),
    EnricherGroup(
        "Artist covers",
        "Find profile artwork for artists in your library.",
        Icons.Filled.Image,
        CustomProviderCategory.ARTIST_COVERS,
        listOf(
            MetadataEnricherOption.ARTIST_IMAGES_DEEZER to "Deezer",
            MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA to "Wikimedia",
        ),
    ),
    EnricherGroup(
        "Tags and details",
        "Fill in genres, dates, credits, and artist details.",
        Icons.Filled.Sell,
        CustomProviderCategory.TAGS,
        listOf(
            MetadataEnricherOption.TAGS_ITUNES to "iTunes",
            MetadataEnricherOption.TAGS_LAST_FM to "Last.fm",
            MetadataEnricherOption.TAGS_MUSICBRAINZ to "MusicBrainz",
            MetadataEnricherOption.TAGS_DISCOGS to "Discogs",
        ),
    ),
    EnricherGroup(
        "Community comments",
        "Download public comments shown in the player.",
        Icons.Filled.Forum,
        CustomProviderCategory.COMMENTS,
        listOf(
            MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC to "YouTube Music",
            MetadataEnricherOption.COMMENTS_SOUNDCLOUD to "SoundCloud",
            MetadataEnricherOption.COMMENTS_LAST_FM to "Last.fm",
        ),
    ),
)
