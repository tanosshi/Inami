package com.tanos.inami.feature.shell.settings.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.shell.R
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

    SettingsSubheader(stringResource(R.string.settings_sound))
    SettingsNavigationRow(
        icon = settingsIconFor(stringResource(R.string.settings_equalizer)),
        title = stringResource(R.string.settings_equalizer),
        subtitle = if (settings.equalizer.enabled) stringResource(R.string.settings_on_2) else stringResource(R.string.settings_off),
        onClick = links.equalizer,
    )
    SettingsFeatureLine(FeatureId.EQUALIZER)
    SwitchRow(
        title = stringResource(R.string.shell_volume_normalization),
        subtitle = stringResource(R.string.settings_quiet_and_loud_songs_play_about_equally),
        checked = settings.volumeNormalizationEnabled,
        onCheckedChange = viewModel::setVolumeNormalizationEnabled,
        feature = FeatureId.VOLUME_LEVELLING,
    )
    SwitchRow(
        title = stringResource(R.string.settings_skip_silence),
        subtitle = stringResource(R.string.settings_long_silence_in_a_song_shrinks_to),
        checked = settings.skipSilence,
        onCheckedChange = viewModel::setSkipSilence,
        feature = FeatureId.SKIP_SILENCE,
    )

    SettingsSubheader(stringResource(R.string.shell_between_songs))
    val transition = settings.songTransition
    SettingsChoiceCard(
        title = TRANSITION_TITLE,
        subtitle = when (transition) {
            SongTransition.NONE -> stringResource(R.string.settings_the_next_song_starts_after_a_short)
            SongTransition.GAPLESS -> stringResource(R.string.settings_no_silence_between_songs_so_albums_play)
            SongTransition.CROSSFADE -> stringResource(R.string.settings_songs_fade_into_each_other_shaped_by)
        },
        options = SongTransition.entries,
        selected = transition,
        onSelect = viewModel::setSongTransition,
        label = SongTransition::label,
    )
    SettingsRevealedRows(transition == SongTransition.CROSSFADE) {
        SettingsSliderRow(
            title = stringResource(R.string.settings_crossfade_duration),
            value = settings.crossfadeDurationMs.toFloat(),
            valueRange = 1_000f..12_000f,
            steps = 10,
            valueLabel = { "${(it / 1_000f).roundToInt()} s" },
            onValueCommit = { viewModel.setCrossfadeDurationMs(it.roundToInt()) },
            icon = settingsIconFor(stringResource(R.string.settings_crossfade_duration)),
        )
    }

    SettingsSubheader(stringResource(R.string.settings_what_plays_next))
    SwitchRow(
        title = stringResource(R.string.shell_smart_shuffle),
        subtitle = stringResource(R.string.settings_shuffle_keeps_songs_together_that_fit),
        checked = settings.smartShuffleEnabled,
        onCheckedChange = viewModel::setSmartShuffleEnabled,
    )
    SmartShuffleOnlineMixSettings()
    if (LocalProviders.current.has(ProviderIds.YOUTUBE)) {
        val autoplay = settings.autoplaySimilarSongs && settings.streamingEnabled
        SwitchRow(
            title = stringResource(R.string.settings_autoplay_online_recommendations),
            subtitle = stringResource(R.string.settings_similar_songs_go_on_when_the_queue),
            checked = autoplay,
            onCheckedChange = viewModel::setAutoplaySimilarSongs,
            feature = FeatureId.AUTOPLAY,
        )
        SwitchRow(
            title = stringResource(R.string.settings_fresh_mix_suggestions),
            subtitle = stringResource(R.string.settings_offers_a_new_mix_after_a_few),
            checked = settings.freshMixSuggestions && autoplay,
            onCheckedChange = viewModel::setFreshMixSuggestions,
            feature = FeatureId.FRESH_MIX,
        )
    }
    SwitchRow(
        title = stringResource(R.string.settings_improve_song_radio_with_last_fm),
        subtitle = stringResource(R.string.settings_songs_close_to_your_taste_come_first),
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
