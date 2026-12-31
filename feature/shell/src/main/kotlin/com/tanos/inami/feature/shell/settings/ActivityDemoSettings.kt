package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.shell.activity.ActivityKind
import com.tanos.inami.feature.shell.activity.BackgroundActivityViewModel
import com.tanos.inami.feature.shell.activity.icon

/** Diagnostics toggles that feed fake jobs into the activity indicator; nothing is saved, so a fresh start clears them. */
@Composable
internal fun ActivityDemoSettings(viewModel: BackgroundActivityViewModel = hiltViewModel()) {
    val demo by viewModel.demo.collectAsStateWithLifecycle()
    val providers = LocalProviders.current
    val visibleKinds = remember(providers) {
        ActivityKind.entries.filter { kind ->
            when (kind) {
                ActivityKind.SOULSEEK, ActivityKind.QUALITY_UPGRADE -> providers.has(ProviderIds.SOULSEEK)
                ActivityKind.DOWNLOADS -> providers.supports(ProviderCapability.DOWNLOAD)
                ActivityKind.PLAYLIST_RESOLVE -> providers.supports(ProviderCapability.STREAM)
                else -> true
            }
        }
    }
    SettingsSubheader("Activity demos")
    SettingsNote("Fake jobs that loop through progress so you can preview the activity indicator. They switch off when the app starts fresh.")
    visibleKinds.forEach { kind ->
        SwitchRow(
            title = "Demo ${kind.demoLabel()}",
            subtitle = "Runs a pretend ${kind.demoLabel()} again and again.",
            checked = kind in demo.kinds,
            onCheckedChange = { viewModel.setDemo(kind, it) },
            icon = kind.icon(),
        )
    }
    SwitchRow(
        title = "Demos end with a problem",
        subtitle = "Finish each demo run as failed instead of successful.",
        checked = demo.endWithProblem,
        onCheckedChange = viewModel::setDemoEndsWithProblem,
    )
    SettingsActionRow(
        title = "Stop all demos",
        subtitle = if (demo.kinds.isEmpty()) "No demos running." else "${demo.kinds.size} running.",
        actionLabel = "Stop",
        onClick = viewModel::stopAllDemos,
        enabled = demo.kinds.isNotEmpty(),
        icon = Icons.Filled.StopCircle,
    )
}

private fun ActivityKind.demoLabel(): String = when (this) {
    ActivityKind.QUALITY_UPGRADE -> "quality upgrade"
    ActivityKind.DOWNLOADS -> "download"
    ActivityKind.SOULSEEK -> "Soulseek download"
    ActivityKind.PLAYLIST_RESOLVE -> "playlist match"
    ActivityKind.ENRICHMENT -> "enrichment"
    ActivityKind.METADATA_APPLY -> "tag save"
    ActivityKind.LIBRARY_SCAN -> "library scan"
    ActivityKind.TRANSLATION -> "translation"
    ActivityKind.LYRICS_INDEX -> "lyrics index"
    ActivityKind.LAST_FM -> "Last.fm"
    ActivityKind.SERVER_LIBRARY -> "server library"
    ActivityKind.STREAMING_REPAIR -> "YouTube repair"
}
