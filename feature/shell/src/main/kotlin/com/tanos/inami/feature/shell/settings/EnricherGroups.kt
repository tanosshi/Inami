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

private class EnricherGroupTemplate(
    val prefix: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val customProviderCategory: CustomProviderCategory,
)

private val enricherGroupTemplates = listOf(
    EnricherGroupTemplate("LYRICS_", "Lyrics", "Lyrics from the sources you trust.", Icons.Filled.Lyrics, CustomProviderCategory.LYRICS),
    EnricherGroupTemplate("COVERS_", "Covers", "Sharp album and song artwork.", Icons.Filled.Image, CustomProviderCategory.COVERS),
    EnricherGroupTemplate(
        "ARTIST_IMAGES_",
        "Artist photos",
        "Pictures of the artists in your library.",
        Icons.Filled.Image,
        CustomProviderCategory.ARTIST_COVERS,
    ),
    EnricherGroupTemplate(
        "TAGS_",
        "Genres & tags",
        "Genres, dates, credits and artist details.",
        Icons.Filled.Sell,
        CustomProviderCategory.TAGS,
    ),
    EnricherGroupTemplate(
        "COMMENTS_",
        "Comments",
        "What people say about a song, shown in the player.",
        Icons.Filled.Forum,
        CustomProviderCategory.COMMENTS,
    ),
)

/**
 * The enricher's groups, holding only sources this build has ([labels] comes from the installed sources). A group
 * with no built-in or installed source is still listed so custom providers can fill it.
 */
fun enricherGroups(labels: Map<MetadataEnricherOption, String>): List<EnricherGroup> = enricherGroupTemplates.map { template ->
    EnricherGroup(
        title = template.title,
        description = template.description,
        icon = template.icon,
        customProviderCategory = template.customProviderCategory,
        options = labels.filterKeys { it.name.startsWith(template.prefix) }.toList(),
    )
}
