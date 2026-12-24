package com.tanos.inami.feature.shell.news

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.isAvailable
import com.tanos.inami.model.ReleaseHighlight
import com.tanos.inami.provider.ui.ProviderEnvironment

/** Where a highlight leads. */
internal data class NewsPlace(val category: SettingsCategory, val settingId: String?)

/** Null when the notes name no place, or one this version of Inami doesn't have. */
internal fun ReleaseHighlight.place(providers: ProviderEnvironment): NewsPlace? {
    val target = open?.takeIf { it.startsWith(SETTINGS) }?.removePrefix(SETTINGS) ?: return null
    val category = SettingsCategory.fromName(target.substringBefore('/')) ?: return null
    return NewsPlace(category, target.substringAfter('/', "").ifEmpty { null }).takeIf { category.isAvailable(providers) }
}

internal val ReleaseHighlight.image: ImageVector
    get() = newsIcons[icon] ?: Icons.Rounded.AutoAwesome

/** The words `release-notes` may use after `icon=`. */
internal val newsIcons: Map<String, ImageVector> = mapOf(
    "library" to Icons.Rounded.LibraryMusic,
    "player" to Icons.Rounded.PlayCircle,
    "info" to Icons.Rounded.Info,
    "lyrics" to Icons.Rounded.Lyrics,
    "download" to Icons.Rounded.CloudDownload,
    "search" to Icons.Rounded.Search,
    "settings" to Icons.Rounded.Tune,
    "sound" to Icons.Rounded.GraphicEq,
    "ambience" to Icons.Rounded.Waves,
    "look" to Icons.Rounded.Palette,
    "widget" to Icons.Rounded.Widgets,
    "security" to Icons.Rounded.Security,
)

private const val SETTINGS = "settings:"
