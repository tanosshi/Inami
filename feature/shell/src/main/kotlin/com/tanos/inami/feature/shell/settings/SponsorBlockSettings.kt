package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.SponsorBlockSettings
import com.tanos.inami.model.SponsorCategory

@Composable
internal fun SponsorBlockSettingsRows(
    settings: SponsorBlockSettings,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    SettingsSubheader("SponsorBlock")
    SwitchRow(
        title = "Skip non-music parts",
        subtitle = "Jump over talking, intros, sponsors and other parts of YouTube videos that the SponsorBlock " +
            "community marked. Lookups never reveal which video is playing.",
        checked = settings.enabled,
        onCheckedChange = { viewModel.setSponsorBlock(settings.copy(enabled = it)) },
    )
    AnimatedVisibility(
        visible = settings.enabled,
        enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
        exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.spatial()),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Skip these parts", style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SponsorCategory.entries.forEach { category ->
                    val selected = category in settings.categories
                    FilterChip(
                        selected = selected,
                        onClick = {
                            haptic.quickClick()
                            viewModel.setSponsorBlock(
                                settings.copy(categories = if (selected) settings.categories - category else settings.categories + category),
                            )
                        },
                        label = { Text(category.label) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Filled.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        shape = RoundedCornerShape(32.dp),
                    )
                }
            }
            Text(
                if (settings.categories.isEmpty()) "Nothing selected, so nothing is skipped." else "Only parts the community marked are skipped; the song itself never is.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    AnimatedVisibility(
        visible = settings.enabled,
        enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
        exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.spatial()),
    ) {
        SwitchRow(
            title = "Keep synced lyrics in time",
            subtitle = "Lyrics follow the song, not the video, so intros and skipped parts never push them out of step.",
            checked = settings.alignLyrics,
            onCheckedChange = { viewModel.setSponsorBlock(settings.copy(alignLyrics = it)) },
        )
    }
    AttributionNote(
        text = "Segment data by SponsorBlock contributors (sponsor.ajay.app), shared under CC BY-NC-SA 4.0.",
        linkLabel = "Licence",
        url = CreditLinks.SPONSORBLOCK_LICENSE,
    )
}
