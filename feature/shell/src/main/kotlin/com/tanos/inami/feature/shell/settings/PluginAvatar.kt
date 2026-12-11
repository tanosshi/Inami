package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.model.InstalledPlugin
import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.PluginType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal data class PluginLook(
    val id: String,
    val type: PluginType,
    val name: String,
    val icon: String,
    val accent: String,
)

internal fun PluginIndexEntry.look() = PluginLook(id, type, name, icon, accent)

internal fun InstalledPlugin.look() = PluginLook(id, type, name, icon, accent.ifBlank { theme?.seedColor.orEmpty() })

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PluginAvatar(look: PluginLook, installed: Boolean, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val swatch = remember(look.accent) { look.accent.takeIf { look.type == PluginType.THEME }?.let(::parsePluginColor) }
    val vector = remember(look.icon) { pluginIconVector(look.icon) }
    val initials = remember(look.name) { pluginInitials(look.name) }
    val identity = remember(look.id) { IdentityShapes[Math.floorMod(look.id.hashCode(), IdentityShapes.size)] }
    val container by animateColorAsState(
        targetValue = swatch ?: if (installed) colors.primaryContainer else colors.secondaryContainer,
        animationSpec = motion.effects(),
        label = "pluginAvatarContainer",
    )
    val content by animateColorAsState(
        targetValue = if (installed) colors.onPrimaryContainer else colors.onSecondaryContainer,
        animationSpec = motion.effects(),
        label = "pluginAvatarContent",
    )
    MorphingShapeBadge(
        from = MaterialShapes.Circle,
        to = identity,
        morphed = installed,
        color = container,
        modifier = modifier.size(size),
    ) {
        when {
            swatch != null -> Unit
            vector != null -> Icon(vector, contentDescription = null, tint = content, modifier = Modifier.size(size / 2))
            else -> Text(initials, style = MaterialTheme.typography.titleMediumEmphasized, color = content, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val IdentityShapes = listOf(
    MaterialShapes.Cookie6Sided,
    MaterialShapes.Cookie9Sided,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.Sunny,
    MaterialShapes.SoftBurst,
    MaterialShapes.Pentagon,
    MaterialShapes.Gem,
    MaterialShapes.Puffy,
)

internal fun pluginInitials(name: String): String {
    val words = name.split(' ', '-', '_')
        .flatMap { it.split(CamelBoundary) }
        .filter { word -> word.any(Char::isLetterOrDigit) }
        .let { words -> words.singleOrNull()?.split('.')?.filter { part -> part.any(Char::isLetterOrDigit) } ?: words }
    return words.take(2).mapNotNull { word -> word.firstOrNull(Char::isLetterOrDigit)?.uppercaseChar() }
        .joinToString("")
        .ifEmpty { "?" }
}

private val CamelBoundary = Regex("(?<=\\p{Ll})(?=\\p{Lu})")

private fun pluginIconVector(path: String): ImageVector? {
    if (path.isBlank()) return null
    return runCatching {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
            .build()
    }.getOrNull()
}

internal fun parsePluginColor(value: String): Color? {
    val hex = value.trim().removePrefix("#")
    if (hex.length != 6) return null
    return hex.toLongOrNull(16)?.takeIf { it >= 0 }?.let { Color(0xFF000000L or it) }
}

private val UpdatedFormat: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

internal fun formatPluginDate(updated: String): String? =
    updated.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it).format(UpdatedFormat) }.getOrNull() }

private val GroupOrder = listOf("Lyrics", "Translation", "Covers", "Artist photos", "Artist logos", "Tags", "Comments")

internal fun pluginGroup(entry: PluginIndexEntry): String = when (entry.type) {
    PluginType.THEME -> "Themes"
    else -> entry.tags.firstOrNull() ?: if (entry.type == PluginType.METADATA) "Custom sources" else "Sources"
}

internal fun pluginGroupRank(group: String): Int = when (group) {
    "Themes" -> Int.MAX_VALUE
    else -> GroupOrder.indexOf(group).takeIf { it >= 0 } ?: GroupOrder.size
}
