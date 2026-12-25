package com.tanos.inami.feature.shell.setup

import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.TelemetryOffDialog
import com.tanos.inami.model.MetadataEnricherOption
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
    lyricsHavePage: Boolean,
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
        title = stringResource(R.string.setup_fill_in_whats_missing),
        subtitle = stringResource(R.string.setup_pick_where_inami_may_look_then_what),
        modifier = modifier,
    ) {
        SetupGroupTitle(stringResource(R.string.setup_sources))
        SetupNoteGroup {
            SetupNoteRow(
                Icons.Rounded.Info,
                stringResource(R.string.setup_nothing_is_selected_for_you_a_source),
            )
            when {
                sourcePlugins.isNotEmpty() -> Unit
                sourcesLoading -> {
                    SetupNoteDivider()
                    SetupNoteRow(Icons.Rounded.CloudDownload, stringResource(R.string.setup_loading_the_sources_you_can_choose_from))
                }
                else -> {
                    SetupNoteDivider()
                    SetupNoteRow(
                        Icons.Rounded.Info,
                        stringResource(R.string.setup_sources_couldnt_load_connect_to_the),
                    )
                }
            }
            SetupNoteDivider()
            SetupNoteRow(Icons.Rounded.Info, stringResource(R.string.setup_every_source_is_free_to_use_and))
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
                        busy -> if (plugin.installed == null) stringResource(R.string.setup_installing) else stringResource(R.string.setup_removing)
                        plugin.entry.hosts.isEmpty() -> plugin.entry.description
                        else -> stringResource(R.string.setup_contacts, plugin.entry.description, plugin.entry.hosts.joinToString())
                    },
                    onClick = {
                        haptic.toggleSwitch()
                        viewModel.toggleSource(plugin)
                    },
                )
            }
        }

        if (groups.isNotEmpty()) SetupGroupTitle(stringResource(R.string.setup_look_for))
        SetupSegmentedColumn {
            groups.forEachIndexed { index, group ->
                val on = group.isOn(settings.metadataEnricherOptions)
                val contactsYouTube = group.options.any { it.first == MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC }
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
                        if (contactsYouTube) {
                            SetupFeatureLine(
                                Icons.Rounded.Warning,
                                stringResource(R.string.setup_contacts_youtube),
                                stringResource(R.string.setup_youre_responsible_for_following_its_rules),
                            )
                        }
                    },
                )
        }

        }

        SetupGroupTitle(stringResource(R.string.shell_automatic))
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 1,
                icon = Icons.Rounded.AutoMode,
                title = stringResource(R.string.setup_look_things_up_by_itself),
                description = stringResource(R.string.setup_starts_in_the_background_when_you_leave),
                checked = autoEnrich,
                onCheckedChange = viewModel::setAutoEnrich,
            )
        }
        var confirmTelemetryOff by remember { mutableStateOf(false) }
        SetupGroupTitle(stringResource(R.string.setup_statistics))
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 1,
                icon = Icons.Rounded.QueryStats,
                title = stringResource(R.string.setup_local_listening_statistics),
                description = stringResource(R.string.setup_records_how_you_use_inami_for_your),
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
            SetupNote(Icons.Rounded.Info, stringResource(R.string.setup_pick_something_to_look_for_above))
        }

        if (lyricsHavePage) return@SetupPageLayout
        SetupGroupTitle(stringResource(R.string.shell_lyrics))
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
