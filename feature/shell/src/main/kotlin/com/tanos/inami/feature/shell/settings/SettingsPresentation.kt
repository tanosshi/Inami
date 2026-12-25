package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SpatialTracking
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.provider.ui.ProviderEnvironment

enum class SettingsGroupTint { PRIMARY, TERTIARY, SECONDARY }

/** Directory blocks in display order, by what a person wants. Each group owns one icon tint so rows read as blocks. */
enum class SettingsCategoryGroup(
    val title: String,
    val tint: SettingsGroupTint,
    val members: List<SettingsCategory>,
) {
    MUSIC(
        "Your music",
        SettingsGroupTint.PRIMARY,
        listOf(
            SettingsCategory.LIBRARY,
            SettingsCategory.METADATA,
            SettingsCategory.DOWNLOADS,
            SettingsCategory.STORAGE,
        ),
    ),
    SOUND(
        "Sound",
        SettingsGroupTint.TERTIARY,
        listOf(
            SettingsCategory.PLAYBACK,
            SettingsCategory.EXTERNAL_AUDIO,
            SettingsCategory.HEAD_GESTURES,
            SettingsCategory.AMBIENCE,
        ),
    ),
    LOOK(
        "Look",
        SettingsGroupTint.SECONDARY,
        listOf(
            SettingsCategory.PERSONALIZATION,
            SettingsCategory.HOME,
            SettingsCategory.PLAYER,
            SettingsCategory.LYRICS,
            SettingsCategory.WIDGETS,
        ),
    ),
    ONLINE(
        "Online",
        SettingsGroupTint.PRIMARY,
        listOf(
            SettingsCategory.PROVIDERS,
            SettingsCategory.REMOTE,
        ),
    ),
    APP(
        "App",
        SettingsGroupTint.TERTIARY,
        listOf(
            SettingsCategory.NOTIFICATIONS,
            SettingsCategory.NETWORKING,
            SettingsCategory.BACKUP_SYNC,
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
    SettingsCategory.DEVICE_CAPABILITIES -> SettingsCategoryGroup.SOUND.tint
    SettingsCategory.TRANSLATION -> SettingsCategoryGroup.LOOK.tint
    SettingsCategory.ADAPTIVE -> SettingsCategoryGroup.APP.tint
    else -> SettingsCategoryGroup.ONLINE.tint
}

internal fun LazyListScope.settingsDirectory(
    rows: Map<SettingsCategoryGroup, List<SettingsCategory>>,
    lines: State<Map<SettingsCategory, String?>>,
    selected: SettingsCategory?,
    onOpenCategory: (SettingsCategory) -> Unit,
) {
    item(key = SettingsCategory.EXPLORE.title, contentType = "settings-directory-row") {
        val onSectionOpened = LocalSettingsSectionTelemetry.current
        InamiSettingsCategoryRow(
            category = SettingsCategory.EXPLORE,
            line = SettingsCategory.EXPLORE.description,
            first = true,
            last = true,
            selected = selected == SettingsCategory.EXPLORE,
            onClick = {
                onSectionOpened(SettingsCategory.EXPLORE.title)
                onOpenCategory(SettingsCategory.EXPLORE)
            },
            modifier = Modifier.padding(top = ExploreRowGap).animateItem(),
        )
    }
    rows.forEach { (group, members) ->
        if (members.isEmpty()) return@forEach
        item(key = "gap-${group.name}", contentType = "settings-directory-gap") {
            Spacer(Modifier.height(GroupGap))
        }
        stickyHeader(key = "header-${group.name}", contentType = "settings-directory-header") {
            SettingsDirectoryHeader(group)
        }
        members.forEachIndexed { index, category ->
            item(key = category.title, contentType = "settings-directory-row") {
                val onSectionOpened = LocalSettingsSectionTelemetry.current
                val live by remember(category, lines) {
                    derivedStateOf { lines.value.let { if (category in it) it[category] ?: category.description else null } }
                }
                InamiSettingsCategoryRow(
                    category = category,
                    line = rememberCategoryProblem(category) ?: live,
                    first = index == 0,
                    last = index == members.lastIndex,
                    selected = category == selected,
                    onClick = {
                        onSectionOpened(category.title)
                        onOpenCategory(category)
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

/** What the directory shows on this phone. Head gestures only join once Galaxy Buds were here. */
internal fun settingsDirectoryRows(
    providers: ProviderEnvironment,
    galaxyBudsSeen: Boolean,
): Map<SettingsCategoryGroup, List<SettingsCategory>> = SettingsCategoryGroup.entries.associateWith { group ->
    group.members.filter { it.isAvailable(providers) && (it != SettingsCategory.HEAD_GESTURES || galaxyBudsSeen) }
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
private val ExploreRowGap = 8.dp
private val GroupOuterCorner = 28.dp
private val GroupInnerCorner = 4.dp
private val PressedInnerCorner = 20.dp
private val GroupItemGap = 3.dp

/** [line] says how things stand right now; null until that is known. */
@Composable
internal fun InamiSettingsCategoryRow(
    category: SettingsCategory,
    line: String?,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val innerCorner by animateDpAsState(
        targetValue = if (pressed) PressedInnerCorner else GroupInnerCorner,
        animationSpec = motion.fastSpatial(),
        label = "settingsRowInnerCorner",
    )
    val top = if (first) GroupOuterCorner else innerCorner
    val bottom = if (last) GroupOuterCorner else innerCorner
    val colors = MaterialTheme.colorScheme
    val (iconContainer, iconTint) = if (selected) {
        colors.primary to colors.onPrimary
    } else {
        settingsToneColors(category.groupTint())
    }

    Box(modifier.fillMaxWidth().padding(top = if (first) 0.dp else GroupItemGap)) {
        Surface(
            onClick = {
                haptic.screenTransition()
                onClick()
            },
            modifier = Modifier.fillMaxWidth(),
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
                    AnimatedContent(
                        targetState = line.orEmpty(),
                        transitionSpec = motion.crossfade(),
                        label = "settingsRowLine",
                    ) { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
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
    SettingsCategory.EXPLORE -> Icons.Filled.Explore
    SettingsCategory.PERSONALIZATION -> Icons.Filled.Palette
    SettingsCategory.NOTIFICATIONS -> Icons.Filled.Notifications
    SettingsCategory.HOME -> Icons.Filled.Home
    SettingsCategory.WIDGETS -> Icons.Filled.Widgets
    SettingsCategory.PLAYBACK -> Icons.Filled.Equalizer
    SettingsCategory.PLAYER -> Icons.Filled.PlayArrow
    SettingsCategory.LYRICS -> Icons.Filled.Lyrics
    SettingsCategory.AMBIENCE -> Icons.Filled.Waves
    SettingsCategory.EXTERNAL_AUDIO -> Icons.Filled.Headphones
    SettingsCategory.LIBRARY -> Icons.Filled.LibraryMusic
    SettingsCategory.METADATA -> Icons.Filled.AutoFixHigh
    SettingsCategory.STORAGE -> Icons.Filled.Storage
    SettingsCategory.PROVIDERS -> Icons.Filled.Hub
    SettingsCategory.SOULSEEK -> SoulseekLogo
    SettingsCategory.YOUTUBE_MUSIC -> YouTubeLogo
    SettingsCategory.TAILDRIVE -> Icons.Rounded.FolderShared
    SettingsCategory.FALLBACKS -> Icons.Rounded.Healing
    SettingsCategory.SPOTIFY -> SpotifyLogo
    SettingsCategory.DOWNLOADS -> Icons.Filled.Download
    SettingsCategory.LAST_FM -> LastFmLogo
    SettingsCategory.NETWORKING -> Icons.Filled.WifiOff
    SettingsCategory.BACKUP_SYNC -> Icons.Filled.Backup
    SettingsCategory.REMOTE -> Icons.Filled.Devices
    SettingsCategory.DIAGNOSTICS -> Icons.AutoMirrored.Rounded.Help
    SettingsCategory.ABOUT -> Icons.Filled.Info
    SettingsCategory.TRANSLATION -> Icons.Filled.Translate
    SettingsCategory.CROSS_SYNCING -> Icons.Filled.Sync
    SettingsCategory.HEAD_GESTURES -> Icons.Filled.SpatialTracking
    SettingsCategory.DEVICE_CAPABILITIES -> Icons.Filled.Memory
    SettingsCategory.PLUGINS -> Icons.Filled.Extension
    SettingsCategory.DISCORD -> DiscordLogo
    SettingsCategory.ADAPTIVE -> Icons.Rounded.AutoAwesome
}
