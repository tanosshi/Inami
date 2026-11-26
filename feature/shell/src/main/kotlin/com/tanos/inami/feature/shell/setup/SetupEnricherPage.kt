package com.tanos.inami.feature.shell.setup

import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tanos.inami.feature.shell.settings.TelemetryOffDialog
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhonelinkErase
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.feature.shell.settings.enricherGroups
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.LyricsSource

private class LyricsChoice(val source: LyricsSource, val icon: ImageVector, val title: String, val description: String)

private val lyricsChoices = listOf(
    LyricsChoice(LyricsSource.PREFER_ONLINE, Icons.Rounded.CloudDownload, "Prefer online", "Fetch synced lyrics, fall back to files."),
    LyricsChoice(LyricsSource.PREFER_LOCAL, Icons.Rounded.FolderOpen, "Prefer local", "Use your .lrc files first."),
    LyricsChoice(LyricsSource.LOCAL_ONLY, Icons.Rounded.SdStorage, "Local only", "Never go online for lyrics."),
    LyricsChoice(LyricsSource.NONE, Icons.Rounded.PhonelinkErase, "None", "Hide lyrics entirely."),
)

@Composable
internal fun SetupEnricherPage(
    settings: AppSettings,
    viewModel: SetupViewModel,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val pendingAutoEnrich by viewModel.autoEnrich.collectAsStateWithLifecycle()
    val autoEnrich = pendingAutoEnrich ?: settings.autoEnrichEnabled
    val providers = LocalProviders.current
    // The guide can't add custom providers, so a group with no source in this build isn't offered here.
    val groups = remember(providers.metadataLabels) { enricherGroups(providers.metadataLabels).filter { it.options.isNotEmpty() } }
    val anyCategory = groups.any { it.isOn(settings.metadataEnricherOptions) }
    val sourcePlugins by viewModel.sourcePlugins.collectAsStateWithLifecycle()
    val sourcesLoading by viewModel.sourcesLoading.collectAsStateWithLifecycle()
    val busySources by viewModel.busySources.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadSources() }

    SetupPageLayout(
        page = SetupPage.ENRICHER,
        title = "What should Inami enrich most?",
        subtitle = "Pick the sources Inami may use, then what matters most. Fine-tune them later in Settings.",
        modifier = modifier,
    ) {
        SetupGroupTitle("Sources")
        SetupNoteGroup {
            SetupNoteRow(
                Icons.Rounded.Info,
                "Nothing is selected for you. A source you pick receives the details of the songs it looks up and your " +
                    "IP address; the servers each one contacts are listed under it.",
            )
            when {
                sourcePlugins.isNotEmpty() -> Unit
                sourcesLoading -> {
                    SetupNoteDivider()
                    SetupNoteRow(Icons.Rounded.CloudDownload, "Loading the sources you can choose from…")
                }
                else -> {
                    SetupNoteDivider()
                    SetupNoteRow(
                        Icons.Rounded.Info,
                        "Sources couldn't load. Connect to the internet, or add them later in Settings › Plugins.",
                    )
                }
            }
            SetupNoteDivider()
            SetupNoteRow(Icons.Rounded.Info, "Every source is free to use and credited in Settings › About.")
        }

        if (sourcePlugins.isNotEmpty()) SetupSegmentedColumn {
            sourcePlugins.forEachIndexed { index, plugin ->
                val busy = plugin.entry.id in busySources
                SetupChoiceCard(
                    corners = OuterCorners.stacked(index, sourcePlugins.size),
                    selected = plugin.installed != null,
                    enabled = !busy && plugin.compatible,
                    icon = Icons.Rounded.Extension,
                    title = plugin.entry.name,
                    description = when {
                        busy -> if (plugin.installed == null) "Installing…" else "Removing…"
                        plugin.entry.hosts.isEmpty() -> plugin.entry.description
                        else -> "${plugin.entry.description}\nContacts ${plugin.entry.hosts.joinToString()}"
                    },
                    onClick = {
                        haptic.toggleSwitch()
                        viewModel.toggleSource(plugin)
                    },
                )
            }
        }

        if (groups.isNotEmpty()) SetupGroupTitle("Enrich")
        SetupSegmentedColumn {
            groups.forEachIndexed { index, group ->
                val on = group.isOn(settings.metadataEnricherOptions)
                val needsYouTube = group.customProviderCategory == CustomProviderCategory.COMMENTS &&
                    !settings.streamingEnabled && providers.has(ProviderIds.YOUTUBE)
                SetupChoiceCard(
                    corners = OuterCorners.stacked(index, groups.size),
                    selected = on,
                    icon = group.icon,
                    title = group.title,
                    description = group.description,
                    onClick = { viewModel.setEnricherGroup(group, !on) },
                    extra = {
                        Text(
                            group.options.joinToString(" · ") { it.second },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (needsYouTube) {
                            SetupFeatureLine(
                                Icons.Rounded.Warning,
                                "Turns on the YouTube engine",
                                "YouTube Music and SoundCloud comments are read through it.",
                            )
                        }
                    },
                )
        }

        }

        SetupGroupTitle("Automatic enrichment")
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 1,
                icon = Icons.Rounded.AutoMode,
                title = "Enrich automatically",
                description = "Starts in the background after this step.",
                checked = autoEnrich,
                onCheckedChange = viewModel::setAutoEnrich,
            )
        }
        var confirmTelemetryOff by remember { mutableStateOf(false) }
        SetupGroupTitle("Statistics")
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 1,
                icon = Icons.Rounded.QueryStats,
                title = "Local listening statistics",
                description = "Records how you use Inami for your own stats and diagnostics. It never leaves this phone.",
                checked = settings.telemetryEnabled,
                onCheckedChange = { enabled -> if (enabled) viewModel.setTelemetry(true) else confirmTelemetryOff = true },
            )
        }
        if (confirmTelemetryOff) {
            TelemetryOffDialog(
                onConfirm = {
                    confirmTelemetryOff = false
                    viewModel.setTelemetry(false)
                },
                onDismiss = { confirmTelemetryOff = false },
            )
        }

        AnimatedVisibility(
            visible = autoEnrich && !anyCategory && settings.customMetadataProviders.none { it.enabled },
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            SetupNote(Icons.Rounded.Info, "Pick at least one category above so there's something to fetch.")
        }

        SetupGroupTitle("Lyrics")
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            val rows = lyricsChoices.chunked(2)
            rows.forEachIndexed { row, pair ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
                    modifier = Modifier.height(IntrinsicSize.Min),
                ) {
                    pair.forEachIndexed { column, choice ->
                        SetupOptionTile(
                            corners = OuterCorners.grid(row, column, rows.size, 2),
                            selected = settings.lyricsSource == choice.source,
                            icon = choice.icon,
                            title = choice.title,
                            description = choice.description,
                            onClick = { viewModel.setLyricsSource(choice.source) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

internal fun lyricsSourceLabel(source: LyricsSource): String = lyricsChoices.first { it.source == source }.title
