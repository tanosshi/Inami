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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.SponsorBlockSettings
import com.tanos.inami.model.SponsorCategory

@Composable
internal fun SponsorBlockSettingsRows(
    settings: SponsorBlockSettings,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    SettingsSubheader(stringResource(R.string.settings_sponsorblock))
    SwitchRow(
        title = stringResource(R.string.settings_skip_non_music_parts),
        subtitle = stringResource(R.string.settings_skip_talking_intros_and_sponsors_marked),
        checked = settings.enabled,
        onCheckedChange = { viewModel.setSponsorBlock(settings.copy(enabled = it)) },
    )
    if (settings.enabled) SettingsExplainer(stringResource(R.string.settings_lookups_never_reveal_which_video_is))
    AnimatedVisibility(
        visible = settings.enabled,
        enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
        exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.spatial()),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_skip_these_parts), style = MaterialTheme.typography.bodyLarge)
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
                        shape = cardShapes.extraLargeIncreased,
                    )
                }
            }
            Text(
                if (settings.categories.isEmpty()) stringResource(R.string.settings_nothing_selected_so_nothing_is_skipped) else stringResource(R.string.settings_only_parts_the_community_marked_are),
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
            title = stringResource(R.string.settings_keep_synced_lyrics_in_time),
            subtitle = stringResource(R.string.settings_lyrics_follow_the_song_not_the_video),
            checked = settings.alignLyrics,
            onCheckedChange = { viewModel.setSponsorBlock(settings.copy(alignLyrics = it)) },
        )
    }
    AttributionNote(
        text = stringResource(R.string.settings_segment_data_by_sponsorblock_contributors),
        linkLabel = stringResource(R.string.settings_licence),
        url = CreditLinks.SPONSORBLOCK_LICENSE,
    )
}
