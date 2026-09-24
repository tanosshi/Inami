package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController

@Composable
fun InamiSettingsCategoryRow(
    category: SettingsCategory,
    enabled: Boolean = true,
    description: String? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.62f)
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = enabled) {
                haptic.screenTransition()
                onClick()
            }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = settingsCategoryIcon(category),
                contentDescription = null,
                modifier = Modifier.size(26.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = category.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description ?: category.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        shape = RoundedCornerShape(32.dp),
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
                    LinearProgressIndicator(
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
    SettingsCategory.PLAYBACK -> Icons.Filled.Bedtime
    SettingsCategory.EXTERNAL_AUDIO -> Icons.Filled.Settings
    SettingsCategory.PLAYER -> Icons.Filled.PlayArrow
    SettingsCategory.LIBRARY -> Icons.Filled.LibraryMusic
    SettingsCategory.METADATA -> Icons.Filled.AutoFixHigh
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
    SettingsCategory.ADVANCED -> Icons.Filled.Settings
}
