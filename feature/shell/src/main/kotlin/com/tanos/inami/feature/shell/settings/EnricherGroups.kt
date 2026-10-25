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
    EnricherGroupTemplate("LYRICS_", "Lyrics", "Download lyrics from the providers you trust.", Icons.Filled.Lyrics, CustomProviderCategory.LYRICS),
    EnricherGroupTemplate("COVERS_", "Covers", "Find higher-quality album and track artwork.", Icons.Filled.Image, CustomProviderCategory.COVERS),
    EnricherGroupTemplate(
        "ARTIST_IMAGES_",
        "Artist covers",
        "Find profile artwork for artists in your library.",
        Icons.Filled.Image,
        CustomProviderCategory.ARTIST_COVERS,
    ),
    EnricherGroupTemplate(
        "TAGS_",
        "Tags and details",
        "Fill in genres, dates, credits, and artist details.",
        Icons.Filled.Sell,
        CustomProviderCategory.TAGS,
    ),
    EnricherGroupTemplate(
        "COMMENTS_",
        "Community comments",
        "Download public comments shown in the player.",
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
