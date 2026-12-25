package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.LastFmPreferences
import com.tanos.inami.model.ScrobbleRule
import kotlin.math.roundToInt

internal const val SCROBBLE_RULES_TITLE = "When a song counts"

private enum class RuleSet(val label: String) {
    STANDARD("Standard"),
    CUSTOM("Custom"),
}

/** Last.fm's own rule fits nearly everyone, so the parts it is made of only show for people who want to change them. */
@Composable
internal fun ScrobbleRules(
    preferences: LastFmPreferences,
    enabled: Boolean,
    onChange: ((LastFmPreferences) -> LastFmPreferences) -> Unit,
) {
    // Custom starts with the standard numbers, so the choice itself has to be remembered until one of them changes.
    var customOpen by rememberSaveable { mutableStateOf(false) }
    val custom = customOpen || !preferences.hasStandardRules
    SettingsChoiceCard(
        title = SCROBBLE_RULES_TITLE,
        subtitle = if (custom) scrobblePreview(preferences) else stringResource(R.string.settings_after_half_the_song_or_4_minutes),
        icon = Icons.AutoMirrored.Rounded.Rule,
        options = RuleSet.entries,
        selected = if (custom) RuleSet.CUSTOM else RuleSet.STANDARD,
        label = RuleSet::label,
        onSelect = { choice ->
            customOpen = choice == RuleSet.CUSTOM
            if (choice == RuleSet.STANDARD) onChange(LastFmPreferences::withStandardRules)
        },
        disabledReason = { if (enabled) null else "Turn on \"$SCROBBLE_TITLE\" first" },
    )
    SettingsRevealedRows(custom && enabled) {
        SettingsChoiceCard(
            title = stringResource(R.string.settings_which_limit_decides),
            icon = Icons.AutoMirrored.Rounded.CallMerge,
            subtitle = preferences.scrobbleRule.description,
            options = ScrobbleRule.entries,
            selected = preferences.scrobbleRule,
            label = ScrobbleRule::label,
            onSelect = { rule -> onChange { it.copy(scrobbleRule = rule) } },
            maxPerLine = 2,
        )
        LimitRow(visible = preferences.scrobbleRule != ScrobbleRule.TIME_ONLY) {
            SettingsSliderRow(
                title = stringResource(R.string.settings_after_this_much_of_the_song),
                icon = Icons.Rounded.Percent,
                value = preferences.scrobblePercent.toFloat(),
                valueRange = 10f..100f,
                steps = 17,
                valueLabel = { "${it.roundToInt()}%" },
                onValueCommit = { value -> onChange { it.copy(scrobblePercent = value.roundToInt()) } },
            )
        }
        LimitRow(visible = preferences.scrobbleRule != ScrobbleRule.PERCENT_ONLY) {
            SettingsSliderRow(
                title = stringResource(R.string.settings_after_listening_for),
                icon = Icons.Rounded.Timer,
                value = preferences.scrobbleAfterSeconds.toFloat(),
                valueRange = SecondsRange,
                steps = 0,
                valueLabel = { formatSeconds(it.roundToInt()) },
                onValueCommit = { value -> onChange { it.copy(scrobbleAfterSeconds = value.roundToInt().snapTo(10)) } },
            )
        }
        SettingsSliderRow(
            title = stringResource(R.string.settings_skip_songs_shorter_than),
            icon = Icons.Rounded.FilterAlt,
            value = preferences.minTrackSeconds.toFloat(),
            valueRange = SecondsRange,
            steps = 0,
            valueLabel = { formatSeconds(it.roundToInt()) },
            onValueCommit = { value -> onChange { it.copy(minTrackSeconds = value.roundToInt().snapTo(5)) } },
        )
    }
}

@Composable
private fun LimitRow(visible: Boolean, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) { content() }
}

internal fun scrobblePreview(preferences: LastFmPreferences): String {
    val target = preferences.scrobbleTargetMs(EXAMPLE_TRACK_SECONDS * 1_000L)
    val example = formatSeconds(EXAMPLE_TRACK_SECONDS)
    return if (target == null) {
        "A song of $example is too short to count with these settings"
    } else {
        "A song of $example counts after ${formatSeconds((target / 1_000L).toInt())}"
    }
}

private fun formatSeconds(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return when {
        minutes == 0 -> "${seconds}s"
        seconds == 0 -> "$minutes min"
        else -> "$minutes:${seconds.toString().padStart(2, '0')}"
    }
}

private fun Int.snapTo(step: Int): Int = ((this + step / 2) / step) * step

private val SecondsRange = 30f..600f
private const val EXAMPLE_TRACK_SECONDS = 225
