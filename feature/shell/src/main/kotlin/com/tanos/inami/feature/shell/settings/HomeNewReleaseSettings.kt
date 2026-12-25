package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.NewReleaseSettings
import kotlin.math.roundToInt

@Composable
internal fun HomeNewReleaseSettings(
    settings: NewReleaseSettings,
    sectionVisible: Boolean,
    onChange: (NewReleaseSettings) -> Unit,
) {
    SettingsSubheader(stringResource(R.string.settings_new_releases))
    if (!sectionVisible) {
        SettingsNote(stringResource(R.string.settings_turn_on_new_releases_under_sections_to))
        return
    }
    HomeNumberSlider(
        title = stringResource(R.string.settings_artists_to_check),
        supporting = stringResource(R.string.settings_your_most_played_artists),
        value = settings.artistLimit,
        range = NewReleaseSettings.ArtistLimitRange,
        valueLabel = { if (it == 1) "Top artist" else "Top $it" },
        onCommit = { onChange(settings.copy(artistLimit = it)) },
    )
    HomeNumberSlider(
        title = stringResource(R.string.settings_minimum_plays),
        value = settings.minPlays,
        range = NewReleaseSettings.MinPlaysRange,
        valueLabel = { if (it == 1) "1 play" else "$it plays" },
        onCommit = { onChange(settings.copy(minPlays = it)) },
    )
    HomeNumberSlider(
        title = stringResource(R.string.settings_counts_as_new_for),
        value = settings.windowDays,
        range = NewReleaseSettings.WindowDaysRange,
        valueLabel = { if (it % 7 == 0) "${it / 7} weeks" else "$it days" },
        onCommit = { onChange(settings.copy(windowDays = it)) },
    )
    SwitchRow(
        title = stringResource(R.string.settings_show_several_releases),
        subtitle = stringResource(R.string.settings_swipe_between_artists),
        checked = settings.showMultiple,
        onCheckedChange = { onChange(settings.copy(showMultiple = it)) },
    )
    AnimatedVisibility(
        visible = settings.showMultiple,
        enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
        exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.spatial()),
    ) {
        HomeNumberSlider(
            title = stringResource(R.string.settings_releases_to_show),
            value = settings.maxShown,
            range = NewReleaseSettings.MaxShownRange,
            valueLabel = { "Up to $it" },
            onCommit = { onChange(settings.copy(maxShown = it)) },
        )
    }
}

@Composable
private fun HomeNumberSlider(
    title: String,
    value: Int,
    range: IntRange,
    valueLabel: (Int) -> String,
    onCommit: (Int) -> Unit,
    supporting: String? = null,
) {
    val haptic = LocalHapticController.current
    var dragging by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(value) { dragging = null }
    val shown = (dragging ?: value).coerceIn(range)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueLabel(shown), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        if (supporting != null) {
            Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = shown.toFloat(),
            onValueChange = {
                val step = it.roundToInt().coerceIn(range)
                if (step != shown) {
                    haptic.infiniteScrollTick()
                    dragging = step
                }
            },
            onValueChangeFinished = { dragging?.let(onCommit) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = valueLabel(shown)
            },
        )
    }
}
