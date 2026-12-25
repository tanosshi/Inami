package com.tanos.inami.feature.shell.storage

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsGroupedColumn
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsSliderRow
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.model.CacheLimits
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val COVER_LIMIT_TITLE = "Space for covers"
internal const val STREAM_LIMIT_TITLE = "Space for streamed songs"

@Composable
internal fun CacheLimitsBlock(limits: CacheLimits?, onChange: (CacheLimits) -> Unit) {
    val shown = limits ?: CacheLimits()
    val streams = LocalProviders.current.supports(ProviderCapability.STREAM)
    SettingsGroupedColumn {
        SettingsSubheader(stringResource(R.string.storage_limits))
        LimitRow(
            title = COVER_LIMIT_TITLE,
            subtitle = stringResource(R.string.storage_covers_youve_seen_show_right_away),
            steps = CacheLimits.COVER_STEPS,
            limitMb = shown.coversMb,
            enabled = limits != null,
            onChange = { onChange(shown.copy(coversMb = it)) },
        )
        if (streams) {
            LimitRow(
                title = STREAM_LIMIT_TITLE,
                subtitle = stringResource(R.string.storage_playing_one_again_needs_no_internet),
                steps = CacheLimits.STREAM_STEPS,
                limitMb = shown.streamsMb,
                enabled = limits != null,
                onChange = { onChange(shown.copy(streamsMb = it)) },
            )
        }
        SettingsNote(
            if (streams) {
                stringResource(R.string.storage_when_its_full_what_you_havent_used)
            } else {
                stringResource(R.string.storage_when_its_full_covers_you_havent_seen)
            },
        )
    }
}

@Composable
private fun LimitRow(
    title: String,
    subtitle: String,
    steps: List<Int>,
    limitMb: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
) {
    SettingsSliderRow(
        title = title,
        subtitle = subtitle,
        value = steps.stepOf(limitMb).toFloat(),
        valueRange = 0f..steps.lastIndex.toFloat(),
        steps = steps.size - 2,
        valueLabel = { step ->
            val mb = steps[step.roundToInt()]
            when {
                mb == CacheLimits.NO_LIMIT -> "No limit"
                mb < 1_024 -> "$mb MB"
                else -> "${mb / 1_024} GB"
            }
        },
        onValueCommit = { onChange(steps[it.roundToInt()]) },
        enabled = enabled,
    )
}

/** The step a saved limit sits on; one from another version lands on the closest. */
internal fun List<Int>.stepOf(limitMb: Int): Int = when {
    limitMb == CacheLimits.NO_LIMIT -> indexOf(CacheLimits.NO_LIMIT)
    else -> indices.filter { this[it] != CacheLimits.NO_LIMIT }.minBy { abs(this[it] - limitMb) }
}
