package com.tanos.inami.feature.shell.settings.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.shell.profile.ProfileViewModel
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.feature.shell.settings.SettingsFeatureLine
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSliderRow
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SmartShuffleOnlineMixSettings
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.SongTransition
import com.tanos.inami.model.songTransition
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import kotlin.math.roundToInt

internal const val TRANSITION_TITLE = "Transition"

@Composable
internal fun PlaybackSettings(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    profiles: ProfileViewModel = hiltViewModel(),
) {
    val links = LocalSettingsLinks.current
    val profile by profiles.profileUiState.collectAsStateWithLifecycle()

    SleepTimerSettings(settings, viewModel)

    SettingsSubheader("Sound")
    SettingsNavigationRow(
        icon = settingsIconFor("Equalizer"),
        title = "Equalizer",
        subtitle = if (settings.equalizer.enabled) "On" else "Off",
        onClick = links.equalizer,
    )
    SettingsFeatureLine(FeatureId.EQUALIZER)
    SwitchRow(
        title = "Volume normalization",
        subtitle = "Quiet and loud songs play about equally loud",
        checked = settings.volumeNormalizationEnabled,
        onCheckedChange = viewModel::setVolumeNormalizationEnabled,
        feature = FeatureId.VOLUME_LEVELLING,
    )

    SettingsSubheader("Between songs")
    val transition = settings.songTransition
    SettingsChoiceCard(
        title = TRANSITION_TITLE,
        subtitle = when (transition) {
            SongTransition.NONE -> "The next song starts after a short pause"
            SongTransition.GAPLESS -> "No silence between songs, so albums play as recorded"
            SongTransition.CROSSFADE -> "Songs fade into each other, shaped by how each one ends"
        },
        options = SongTransition.entries,
        selected = transition,
        onSelect = viewModel::setSongTransition,
        label = SongTransition::label,
    )
    SettingsRevealedRows(transition == SongTransition.CROSSFADE) {
        SettingsSliderRow(
            title = "Crossfade duration",
            value = settings.crossfadeDurationMs.toFloat(),
            valueRange = 1_000f..12_000f,
            steps = 10,
            valueLabel = { "${(it / 1_000f).roundToInt()} s" },
            onValueCommit = { viewModel.setCrossfadeDurationMs(it.roundToInt()) },
            icon = settingsIconFor("Crossfade duration"),
        )
    }

    SettingsSubheader("What plays next")
    SwitchRow(
        title = "Smart shuffle",
        subtitle = "Shuffle keeps songs together that fit",
        checked = settings.smartShuffleEnabled,
        onCheckedChange = viewModel::setSmartShuffleEnabled,
    )
    SmartShuffleOnlineMixSettings()
    if (LocalProviders.current.has(ProviderIds.YOUTUBE)) {
        val autoplay = settings.autoplaySimilarSongs && settings.streamingEnabled
        SwitchRow(
            title = "Autoplay online recommendations",
            subtitle = "Similar songs go on when the queue ends",
            checked = autoplay,
            onCheckedChange = viewModel::setAutoplaySimilarSongs,
            feature = FeatureId.AUTOPLAY,
        )
        SwitchRow(
            title = "Fresh mix suggestions",
            subtitle = "Offers a new mix after a few skips or a long break",
            checked = settings.freshMixSuggestions && autoplay,
            onCheckedChange = viewModel::setFreshMixSuggestions,
            feature = FeatureId.FRESH_MIX,
        )
    }
    SwitchRow(
        title = "Improve Song Radio with Last.fm",
        subtitle = "Songs close to your taste come first",
        checked = settings.lastFmRecommendationImprovementEnabled && profile.isLoggedIn,
        onCheckedChange = viewModel::setLastFmRecommendationImprovementEnabled,
        feature = FeatureId.LAST_FM_RADIO,
    )
}

internal val SongTransition.label: String
    get() = when (this) {
        SongTransition.NONE -> "None"
        SongTransition.GAPLESS -> "Gapless"
        SongTransition.CROSSFADE -> "Crossfade"
    }
