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
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.NewReleaseSettings
import kotlin.math.roundToInt

@Composable
internal fun HomeNewReleaseSettings(
    settings: NewReleaseSettings,
    sectionVisible: Boolean,
    onChange: (NewReleaseSettings) -> Unit,
) {
    SettingsSubheader("New releases")
    if (!sectionVisible) {
        SettingsNote("Turn on New releases under Sections to see fresh music from the artists you play most.")
        return
    }
    HomeNumberSlider(
        title = "Artists to check",
        supporting = "Your most played artists, from the top down.",
        value = settings.artistLimit,
        range = NewReleaseSettings.ArtistLimitRange,
        valueLabel = { if (it == 1) "Top artist" else "Top $it" },
        onCommit = { onChange(settings.copy(artistLimit = it)) },
    )
    HomeNumberSlider(
        title = "Minimum plays",
        supporting = "Skip artists you have played fewer times than this.",
        value = settings.minPlays,
        range = NewReleaseSettings.MinPlaysRange,
        valueLabel = { if (it == 1) "1 play" else "$it plays" },
        onCommit = { onChange(settings.copy(minPlays = it)) },
    )
    HomeNumberSlider(
        title = "Counts as new for",
        supporting = "How long after release something still shows up.",
        value = settings.windowDays,
        range = NewReleaseSettings.WindowDaysRange,
        valueLabel = { if (it % 7 == 0) "${it / 7} weeks" else "$it days" },
        onCommit = { onChange(settings.copy(windowDays = it)) },
    )
    SwitchRow(
        title = "Show several releases",
        subtitle = "Swipe between new releases from different artists.",
        checked = settings.showMultiple,
        onCheckedChange = { onChange(settings.copy(showMultiple = it)) },
    )
    AnimatedVisibility(
        visible = settings.showMultiple,
        enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
        exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.spatial()),
    ) {
        HomeNumberSlider(
            title = "Releases to show",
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
