package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.model.CrossSyncMethod
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.SyncProvider

@Composable
fun CrossSyncingScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = "Cross-syncing", onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SwitchRow(
                title = "Enable cross-syncing",
                subtitle = "Keep your library and your music account playlists in sync.",
                checked = settings.crossSyncEnabled,
                onCheckedChange = viewModel::setCrossSyncEnabled,
            )

            if (settings.crossSyncEnabled) {
                val providers = settings.crossSyncProviders

                SectionLabel("Providers")
                ChipRow {
                    FilterChip(
                        selected = SyncProvider.YOUTUBE_MUSIC in providers,
                        onClick = {
                            viewModel.setCrossSyncProviders(
                                if (SyncProvider.YOUTUBE_MUSIC in providers) {
                                    providers - SyncProvider.YOUTUBE_MUSIC
                                } else {
                                    providers + SyncProvider.YOUTUBE_MUSIC
                                },
                            )
                        },
                        label = { Text("YouTube Music") },
                    )
                    FilterChip(
                        selected = false,
                        enabled = false,
                        onClick = {},
                        label = { Text("Spotify (soon)") },
                    )
                }

                SectionLabel("What to look out for")
                ChipRow {
                    FilterChip(
                        selected = settings.crossSyncStrategy == CrossSyncStrategy.ADDED_DATE,
                        onClick = { viewModel.setCrossSyncStrategy(CrossSyncStrategy.ADDED_DATE) },
                        label = { Text("Added date") },
                    )
                    FilterChip(
                        selected = settings.crossSyncStrategy == CrossSyncStrategy.MAIN_SOURCE,
                        onClick = { viewModel.setCrossSyncStrategy(CrossSyncStrategy.MAIN_SOURCE) },
                        label = { Text("Main source") },
                    )
                }

                if (settings.crossSyncStrategy == CrossSyncStrategy.MAIN_SOURCE) {
                    SectionLabel("Main source")
                    ChipRow {
                        FilterChip(
                            selected = settings.crossSyncMainSource == SyncProvider.YOUTUBE_MUSIC,
                            onClick = { viewModel.setCrossSyncMainSource(SyncProvider.YOUTUBE_MUSIC) },
                            label = { Text("YouTube Music") },
                        )
                        FilterChip(
                            selected = false,
                            enabled = false,
                            onClick = {},
                            label = { Text("Spotify") },
                        )
                    }
                }

                SectionLabel("When to sync")
                ChipRow {
                    CrossSyncTrigger.entries.forEach { option ->
                        FilterChip(
                            selected = settings.crossSyncTrigger == option,
                            onClick = { viewModel.setCrossSyncTrigger(option) },
                            label = { Text(triggerLabel(option)) },
                        )
                    }
                }

                SectionLabel("Sync method (debug)")
                Text(
                    "Two strategies are being trialled; the weaker one will be removed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ChipRow {
                    CrossSyncMethod.entries.forEach { option ->
                        FilterChip(
                            selected = settings.crossSyncMethod == option,
                            onClick = { viewModel.setCrossSyncMethod(option) },
                            label = { Text(methodLabel(option)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

private fun triggerLabel(trigger: CrossSyncTrigger): String = when (trigger) {
    CrossSyncTrigger.MANUAL -> "Manual"
    CrossSyncTrigger.ON_LAUNCH -> "On launch"
    CrossSyncTrigger.PERIODIC -> "Periodic"
}

private fun methodLabel(method: CrossSyncMethod): String = when (method) {
    CrossSyncMethod.METHOD_A -> "Method A"
    CrossSyncMethod.METHOD_B -> "Method B"
}
