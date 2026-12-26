package com.tanos.inami.feature.shell.settings.playback

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.QueueEnd

/** Similar songs come from an online source, so that choice is only there in a build and setup that has one. */
@Composable
internal fun QueueEndRow(settings: AppSettings, onSelect: (QueueEnd) -> Unit) {
    val inThisBuild = LocalProviders.current.has(ProviderIds.YOUTUBE)
    val similarWorks = inThisBuild && settings.streamingEnabled
    val shown = if (settings.queueEnd == QueueEnd.SIMILAR && !similarWorks) QueueEnd.STOP else settings.queueEnd
    val labels = mapOf(
        QueueEnd.STOP to stringResource(R.string.settings_queue_end_stop),
        QueueEnd.SIMILAR to stringResource(R.string.settings_queue_end_similar),
        QueueEnd.LIBRARY to stringResource(R.string.settings_queue_end_library),
    )
    SettingsChoiceCard(
        title = stringResource(R.string.settings_queue_end),
        subtitle = when (shown) {
            QueueEnd.STOP -> stringResource(
                if (inThisBuild && !similarWorks) R.string.settings_queue_end_stop_help_offline else R.string.settings_queue_end_stop_help,
            )
            QueueEnd.SIMILAR -> stringResource(
                if (settings.networking.isOffline) R.string.settings_queue_end_similar_help_offline else R.string.settings_queue_end_similar_help,
            )
            QueueEnd.LIBRARY -> stringResource(R.string.settings_queue_end_library_help)
        },
        options = QueueEnd.entries.filter { it != QueueEnd.SIMILAR || similarWorks },
        selected = shown,
        onSelect = onSelect,
        label = labels::getValue,
        optionIcon = QueueEnd::icon,
    )
}

private val QueueEnd.icon: ImageVector
    get() = when (this) {
        QueueEnd.STOP -> Icons.Rounded.Stop
        QueueEnd.SIMILAR -> Icons.Rounded.AutoAwesome
        QueueEnd.LIBRARY -> Icons.Rounded.LibraryMusic
    }
