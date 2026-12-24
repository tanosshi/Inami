package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsRowText
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.rememberSettingsCardSurface
import com.tanos.inami.feature.shell.settings.settingsCardSurface
import com.tanos.inami.model.EnrichmentContext

/** Which moments may start a lookup without being asked. */
@Composable
internal fun LookupMomentsScreen(
    onNavigateUp: () -> Unit,
    viewModel: SongInfoSourcesViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    SongInfoScaffold(title = "When to look things up", onNavigateUp = onNavigateUp, snackbar = rememberUndoSnackbar(viewModel)) {
        val current = settings ?: return@SongInfoScaffold
        val level = current.lookupLevel()
        SettingsSubheader("Inami looks things up")
        LookupLevel.entries.forEach { option ->
            key(option) { LevelRow(option, selected = option == level) { viewModel.setMoments(option) } }
        }
        if (level == null) SettingsNote("You mixed the moments yourself. Picking one of these replaces your mix.")
        SettingsNote(
            if (current.autoEnrichEnabled) "Songs you add to this phone are enriched by themselves. That switch is on the Song info page."
            else "Songs you add to this phone wait until you press Enrich.",
        )
        SettingsAdvancedSection(
            stateKey = "lookupMoments",
            titles = EnrichmentContext.entries.mapTo(HashSet()) { it.label },
            title = "Customise",
            subtitle = "${current.enricherBehavior.contexts.size} of ${EnrichmentContext.entries.size} moments on",
        ) {
            EnrichmentContext.entries.forEach { moment ->
                key(moment) {
                    SwitchRow(
                        title = moment.label,
                        subtitle = moment.description,
                        checked = current.enricherBehavior.allows(moment),
                        onCheckedChange = { viewModel.setMoment(moment, it) },
                        icon = moment.icon,
                    )
                }
            }
        }
    }
}

@Composable
private fun LevelRow(level: LookupLevel, selected: Boolean, onSelect: () -> Unit) {
    val haptic = LocalHapticController.current
    val surface = rememberSettingsCardSurface()
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, if (selected) colors.secondaryContainer else colors.surfaceContainer, RectangleShape)
            .selectable(
                selected = selected,
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
                role = Role.RadioButton,
            ) {
                if (!selected) {
                    haptic.toggleSwitch()
                    onSelect()
                }
            }
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        SettingsRowText(
            title = level.title,
            subtitle = level.description,
            subtitleColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

private val EnrichmentContext.icon: ImageVector
    get() = when (this) {
        EnrichmentContext.STREAMING -> Icons.Rounded.PlayCircle
        EnrichmentContext.SEARCH -> Icons.Rounded.Search
        EnrichmentContext.ARTIST_PAGES -> Icons.Rounded.Person
        EnrichmentContext.PLAYLISTS -> Icons.AutoMirrored.Rounded.QueueMusic
        EnrichmentContext.DOWNLOADS -> Icons.Rounded.Download
        EnrichmentContext.LAST_FM -> Icons.Rounded.GraphicEq
        EnrichmentContext.LYRICS -> Icons.Rounded.Lyrics
    }
