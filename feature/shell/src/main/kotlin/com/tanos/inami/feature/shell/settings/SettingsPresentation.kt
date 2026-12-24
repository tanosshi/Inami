package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.model.FeatureId
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SpatialTracking
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.ProviderEnvironment

enum class SettingsGroupTint { PRIMARY, TERTIARY, SECONDARY }

/** Directory blocks in display order. A group holds at most six rows, and each group owns one icon tint so rows read as blocks. */
enum class SettingsCategoryGroup(
    val title: String,
    val tint: SettingsGroupTint,
    val members: List<SettingsCategory>,
) {
    APPEARANCE(
        "Appearance",
        SettingsGroupTint.PRIMARY,
        listOf(
            SettingsCategory.PERSONALIZATION,
            SettingsCategory.NAVIGATION,
            SettingsCategory.HOME,
            SettingsCategory.COLLECTIONS,
            SettingsCategory.WIDGETS,
        ),
    ),
    LISTENING(
        "Listening",
        SettingsGroupTint.TERTIARY,
        listOf(
            SettingsCategory.PLAYBACK,
            SettingsCategory.PLAYER,
            SettingsCategory.LYRICS,
            SettingsCategory.TRANSLATION,
            SettingsCategory.EXTERNAL_AUDIO,
            SettingsCategory.AMBIENCE,
        ),
    ),
    LIBRARY(
        "Library",
        SettingsGroupTint.SECONDARY,
        listOf(
            SettingsCategory.LIBRARY,
            SettingsCategory.DOWNLOADS,
            SettingsCategory.METADATA,
            SettingsCategory.STORAGE,
        ),
    ),
    ONLINE(
        "Online",
        SettingsGroupTint.PRIMARY,
        listOf(
            SettingsCategory.PROVIDERS,
            SettingsCategory.YOUTUBE_MUSIC,
            SettingsCategory.SPOTIFY,
            SettingsCategory.SOULSEEK,
            SettingsCategory.LAST_FM,
            SettingsCategory.DISCORD,
        ),
    ),
    SYSTEM(
        "System",
        SettingsGroupTint.TERTIARY,
        listOf(
            SettingsCategory.NOTIFICATIONS,
            SettingsCategory.NETWORKING,
            SettingsCategory.BACKUP_SYNC,
            SettingsCategory.REMOTE,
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

fun SettingsCategory.groupTint(): SettingsGroupTint = SettingsCategoryGroup.of(this)?.tint ?: when (this) {
    SettingsCategory.HEAD_GESTURES,
    SettingsCategory.DEVICE_CAPABILITIES,
    -> SettingsCategoryGroup.LISTENING.tint
    SettingsCategory.PLUGINS, SettingsCategory.METADATA_PROGRESS -> SettingsCategoryGroup.LIBRARY.tint
    SettingsCategory.CROSS_SYNCING -> SettingsCategoryGroup.ONLINE.tint
    else -> SettingsGroupTint.SECONDARY
}

@Immutable
data class SettingsDirectoryRowState(
    val enabled: Boolean = true,
    val description: String? = null,
    /** Asked for before the page opens. */
    val feature: FeatureId? = null,
)

internal fun LazyListScope.settingsDirectory(
    providers: ProviderEnvironment,
    selected: SettingsCategory?,
    rowState: (SettingsCategory) -> SettingsDirectoryRowState,
    onOpenCategory: (SettingsCategory) -> Unit,
) {
    SettingsCategoryGroup.entries.forEach { group ->
        val members = group.members.filter { it.isAvailable(providers) }
        if (members.isEmpty()) return@forEach
        item(key = "gap-${group.name}", contentType = "settings-directory-gap") {
            Spacer(Modifier.height(GroupGap))
        }
        stickyHeader(key = "header-${group.name}", contentType = "settings-directory-header") {
            SettingsDirectoryHeader(group)
        }
        members.forEach { category ->
            item(key = category.title, contentType = "settings-directory-row") {
                val onSectionOpened = LocalSettingsSectionTelemetry.current
                val state = rowState(category)
                val health = LocalFeatureHealth.current
                InamiSettingsCategoryRow(
                    category = category,
                    enabled = state.enabled,
                    description = rememberCategoryProblem(category) ?: state.description,
                    selected = category == selected,
                    onClick = {
                        onSectionOpened(category.title)
                        health.toggle(state.feature, true) { onOpenCategory(category) }
                    },
                )
            }
        }
    }
}

@Composable
private fun SettingsDirectoryHeader(group: SettingsCategoryGroup) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = group.title,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = when (group.tint) {
            SettingsGroupTint.PRIMARY -> colors.primary
            SettingsGroupTint.TERTIARY -> colors.tertiary
            SettingsGroupTint.SECONDARY -> colors.secondary
        },
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(start = 8.dp, top = 8.dp, bottom = 10.dp)
            .semantics { heading() },
    )
}

private val GroupGap = 24.dp
private val GroupOuterCorner = 28.dp
private val GroupInnerCorner = 4.dp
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
    val innerCorner by animateDpAsState(
        targetValue = if (pressed) PressedInnerCorner else GroupInnerCorner,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "settingsRowInnerCorner",
    )
    val top = if (isFirst) GroupOuterCorner else innerCorner
    val bottom = if (isLast) GroupOuterCorner else innerCorner
    val colors = MaterialTheme.colorScheme
    val (iconContainer, iconTint) = if (selected) {
        colors.primary to colors.onPrimary
    } else {
        settingsToneColors(category.groupTint())
    }
    val contentAlpha = if (enabled) 1f else SettingsDisabledAlpha

    Box(Modifier.fillMaxWidth().padding(top = if (isFirst) 0.dp else GroupItemGap)) {
        Surface(
            onClick = {
                haptic.screenTransition()
                onClick()
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
            color = if (selected) colors.secondaryContainer else colors.surfaceContainer,
            interactionSource = interactionSource,
        ) {
            Row(
                modifier = Modifier
                    .alpha(contentAlpha)
                    .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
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
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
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
    SettingsCategory.NOTIFICATIONS -> Icons.Filled.Notifications
    SettingsCategory.NAVIGATION -> Icons.Filled.WebAsset
    SettingsCategory.HOME -> Icons.Filled.Home
    SettingsCategory.WIDGETS -> Icons.Filled.Widgets
    SettingsCategory.PLAYBACK -> Icons.Filled.Equalizer
    SettingsCategory.PLAYER -> Icons.Filled.PlayArrow
    SettingsCategory.LYRICS -> Icons.Filled.Lyrics
    SettingsCategory.AMBIENCE -> Icons.Filled.Waves
    SettingsCategory.EXTERNAL_AUDIO -> Icons.Filled.Headphones
    SettingsCategory.LIBRARY -> Icons.Filled.LibraryMusic
    SettingsCategory.COLLECTIONS -> Icons.Filled.GridView
    SettingsCategory.METADATA -> Icons.Filled.AutoFixHigh
    SettingsCategory.STORAGE -> Icons.Filled.Storage
    SettingsCategory.PROVIDERS -> Icons.Filled.Stream
    SettingsCategory.SOULSEEK -> SoulseekLogo
    SettingsCategory.YOUTUBE_MUSIC -> YouTubeMusicLogo
    SettingsCategory.SPOTIFY -> SpotifyLogo
    SettingsCategory.DOWNLOADS -> Icons.Filled.Download
    SettingsCategory.LAST_FM -> LastFmLogo
    SettingsCategory.NETWORKING -> Icons.Filled.WifiOff
    SettingsCategory.BACKUP_SYNC -> Icons.Filled.Backup
    SettingsCategory.REMOTE -> Icons.Filled.Devices
    SettingsCategory.DIAGNOSTICS -> Icons.Filled.BugReport
    SettingsCategory.ABOUT -> Icons.Filled.Info
    SettingsCategory.TRANSLATION -> Icons.Filled.Translate
    SettingsCategory.CROSS_SYNCING -> Icons.Filled.Sync
    SettingsCategory.HEAD_GESTURES -> Icons.Filled.SpatialTracking
    SettingsCategory.DEVICE_CAPABILITIES -> Icons.Filled.Memory
    SettingsCategory.PLUGINS -> Icons.Filled.Extension
    SettingsCategory.METADATA_PROGRESS -> Icons.Filled.Sync
    SettingsCategory.DISCORD -> DiscordLogo
}
