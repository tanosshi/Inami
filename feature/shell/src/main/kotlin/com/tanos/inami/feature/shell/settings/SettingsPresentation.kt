package com.tanos.inami.feature.shell.settings

import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SpatialTracking
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.tanos.inami.provider.ui.LocalProviders
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController

enum class SettingsGroupTint { PRIMARY, TERTIARY, SECONDARY }

/** Directory blocks. A group holds at most five rows, and each group owns one icon tint so rows read as blocks. */
enum class SettingsCategoryGroup(
    val title: String,
    val tint: SettingsGroupTint,
    val members: List<SettingsCategory>,
) {
    APPEARANCE(
        "Appearance",
        SettingsGroupTint.PRIMARY,
        listOf(SettingsCategory.THEME, SettingsCategory.PERSONALIZATION, SettingsCategory.HOME, SettingsCategory.WIDGETS),
    ),
    PLAYBACK(
        "Playback",
        SettingsGroupTint.TERTIARY,
        listOf(
            SettingsCategory.PLAYBACK,
            SettingsCategory.PLAYER,
            SettingsCategory.LYRICS,
            SettingsCategory.NOTIFICATIONS,
        ),
    ),
    AUDIO(
        "Audio & devices",
        SettingsGroupTint.SECONDARY,
        listOf(
            SettingsCategory.EXTERNAL_AUDIO,
            SettingsCategory.AMBIENCE,
            SettingsCategory.HEAD_GESTURES,
            SettingsCategory.DEVICE_CAPABILITIES,
        ),
    ),
    LIBRARY(
        "Library",
        SettingsGroupTint.PRIMARY,
        listOf(
            SettingsCategory.LIBRARY,
            SettingsCategory.PLAYLISTS,
            SettingsCategory.METADATA,
            SettingsCategory.SEARCH,
            SettingsCategory.PLUGINS,
        ),
    ),
    ONLINE(
        "Online",
        SettingsGroupTint.TERTIARY,
        listOf(
            SettingsCategory.PROVIDERS,
            SettingsCategory.YOUTUBE_MUSIC,
            SettingsCategory.CROSS_SYNCING,
            SettingsCategory.LAST_FM,
            SettingsCategory.TRANSLATION,
        ),
    ),
    NETWORK(
        "Network",
        SettingsGroupTint.SECONDARY,
        listOf(
            SettingsCategory.NETWORKING,
            SettingsCategory.DOWNLOADS,
            SettingsCategory.REMOTE,
        ),
    ),
    SYSTEM(
        "System",
        SettingsGroupTint.PRIMARY,
        listOf(
            SettingsCategory.STORAGE,
            SettingsCategory.BACKUP_SYNC,
            SettingsCategory.RECYCLING_BIN,
            SettingsCategory.DIAGNOSTICS,
            SettingsCategory.ABOUT,
        ),
    ),
    ;

    companion object {
        private val byCategory: Map<SettingsCategory, SettingsCategoryGroup> =
            entries.flatMap { group -> group.members.map { it to group } }.toMap()

        fun of(category: SettingsCategory): SettingsCategoryGroup? = byCategory[category]
    }
}

private val GroupOuterCorner = 28.dp
private val GroupInnerCorner = 6.dp
private val PressedInnerCorner = 20.dp
private val GroupItemGap = 3.dp

@Composable
fun InamiSettingsCategoryRow(
    category: SettingsCategory,
    enabled: Boolean = true,
    description: String? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val providers = LocalProviders.current
    val group = remember(category) { SettingsCategoryGroup.of(category) }
    val members = remember(group, providers) { group?.members?.filter { it.isAvailable(providers) }.orEmpty() }
    val index = members.indexOf(category).coerceAtLeast(0)
    val isFirst = index == 0
    val isLast = index >= members.lastIndex
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cornerSpring = InamiMotion.current.tuned<Dp>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)
    val innerCorner by animateDpAsState(
        targetValue = if (pressed) PressedInnerCorner else GroupInnerCorner,
        animationSpec = cornerSpring,
        label = "settingsRowInnerCorner",
    )
    val top = if (isFirst) GroupOuterCorner else innerCorner
    val bottom = if (isLast) GroupOuterCorner else innerCorner
    val colors = MaterialTheme.colorScheme
    val (iconContainer, iconTint) = when {
        selected -> colors.primary to colors.onPrimary
        group?.tint == SettingsGroupTint.TERTIARY -> colors.tertiaryContainer to colors.onTertiaryContainer
        group?.tint == SettingsGroupTint.SECONDARY -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.primaryContainer to colors.onPrimaryContainer
    }

    Column(Modifier.fillMaxWidth().padding(top = if (isFirst) 0.dp else GroupItemGap)) {
        if (isFirst && group != null) {
            Text(
                text = group.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = colors.primary,
                modifier = Modifier.padding(start = 8.dp, top = 24.dp, bottom = 10.dp),
            )
        }
        Surface(
            onClick = {
                haptic.screenTransition()
                onClick()
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.62f),
            shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
            color = if (selected) colors.secondaryContainer else colors.surfaceContainer,
            interactionSource = interactionSource,
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SettingsIconTile(settingsCategoryIcon(category), iconContainer, iconTint)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = description ?: category.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun InamiSettingsIntroCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    progress: Float? = null,
) {
    val haptic = LocalHapticController.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLargeIncreased,
        color = MaterialTheme.colorScheme.primaryContainer,
        onClick = { onClick?.let { haptic.quickClick(); it() } },
        enabled = onClick != null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = when {
                            progress != null -> Icons.Filled.Download
                            onClick != null -> Icons.Filled.Info
                            else -> Icons.Filled.Tune
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                )
                if (progress != null) {
                    LinearWavyProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

fun settingsCategoryIcon(category: SettingsCategory): ImageVector = when (category) {
    SettingsCategory.PERSONALIZATION -> Icons.Filled.Palette
    SettingsCategory.THEME -> Icons.Filled.Tune
    SettingsCategory.HOME -> Icons.Filled.Home
    SettingsCategory.WIDGETS -> Icons.Filled.Widgets
    SettingsCategory.PLAYBACK -> Icons.Filled.Bedtime
    SettingsCategory.AMBIENCE -> Icons.Filled.Waves
    SettingsCategory.EXTERNAL_AUDIO -> Icons.Filled.Settings
    SettingsCategory.HEAD_GESTURES -> Icons.Filled.SpatialTracking
    SettingsCategory.DEVICE_CAPABILITIES -> Icons.Filled.Memory
    SettingsCategory.STORAGE -> Icons.Filled.Storage
    SettingsCategory.PLAYER -> Icons.Filled.PlayArrow
    SettingsCategory.LYRICS -> Icons.Filled.Lyrics
    SettingsCategory.NOTIFICATIONS -> Icons.Filled.Notifications
    SettingsCategory.LIBRARY -> Icons.Filled.LibraryMusic
    SettingsCategory.METADATA -> Icons.Filled.AutoFixHigh
    SettingsCategory.PLUGINS -> Icons.Filled.Extension
    SettingsCategory.SEARCH -> Icons.Filled.Search
    SettingsCategory.PLAYLISTS -> Icons.AutoMirrored.Filled.QueueMusic
    SettingsCategory.TRANSLATION -> Icons.Filled.Translate
    SettingsCategory.LAST_FM -> Icons.Filled.Person
    SettingsCategory.PROVIDERS -> Icons.Filled.Cloud
    SettingsCategory.REMOTE -> Icons.Filled.Devices
    SettingsCategory.NETWORKING -> Icons.Filled.Wifi
    SettingsCategory.DOWNLOADS -> Icons.Filled.Download
    SettingsCategory.YOUTUBE_MUSIC -> Icons.Filled.PlayCircle
    SettingsCategory.BACKUP_SYNC -> Icons.Filled.Backup
    SettingsCategory.RECYCLING_BIN -> Icons.Filled.Recycling
    SettingsCategory.CROSS_SYNCING -> Icons.Filled.Sync
    SettingsCategory.METADATA_PROGRESS -> Icons.Filled.Sync
    SettingsCategory.DIAGNOSTICS -> Icons.Filled.BugReport
    SettingsCategory.ABOUT -> Icons.Filled.Info
}
