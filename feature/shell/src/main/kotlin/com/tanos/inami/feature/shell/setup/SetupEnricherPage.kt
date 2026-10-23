package com.tanos.inami.feature.shell.setup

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
    val anyCategory = enricherGroups.any { it.isOn(settings.metadataEnricherOptions) }

    SetupPageLayout(
        page = SetupPage.ENRICHER,
        title = "What should Inami enrich most?",
        subtitle = "Pick what matters. Each choice turns on every source for it; fine-tune them later in Settings.",
        modifier = modifier,
    ) {
        SetupSegmentedColumn {
            enricherGroups.forEachIndexed { index, group ->
                val on = group.isOn(settings.metadataEnricherOptions)
                val needsYouTube = group.customProviderCategory == CustomProviderCategory.COMMENTS && !settings.streamingEnabled
                SetupChoiceCard(
                    corners = OuterCorners.stacked(index, enricherGroups.size),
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
