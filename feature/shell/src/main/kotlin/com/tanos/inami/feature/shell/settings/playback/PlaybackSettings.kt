package com.tanos.inami.feature.shell.settings.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.tanos.inami.model.SongGapRange
import com.tanos.inami.model.SongTransition
import com.tanos.inami.model.songTransition
import com.tanos.inami.feature.player.SpeedPitchSheet
import com.tanos.inami.feature.player.summary
import com.tanos.inami.model.PlaybackRate
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import kotlin.math.roundToInt

internal const val TRANSITION_TITLE = "Transition"
private const val SPEED_PITCH_TITLE = "Speed and pitch"

@Composable
private fun SpeedPitchRow(rate: PlaybackRate) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    SettingsNavigationRow(
        icon = settingsIconFor(SPEED_PITCH_TITLE),
        title = SPEED_PITCH_TITLE,
        subtitle = rate.summary() ?: stringResource(R.string.settings_speed_pitch_normal),
        onClick = { choosing = true },
    )
    if (choosing) SpeedPitchSheet(onDismiss = { choosing = false })
}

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
    SpeedPitchRow(settings.playbackRate)
    SoundEffectsRow(settings.soundShape)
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
    SettingsRevealedRows(transition == SongTransition.NONE) {
        val shortPause = stringResource(R.string.settings_song_gap_short)
        SettingsSliderRow(
            title = stringResource(R.string.settings_song_gap),
            value = settings.songGapSeconds.toFloat(),
            valueRange = SongGapRange.first.toFloat()..SongGapRange.last.toFloat(),
            steps = SongGapRange.last - SongGapRange.first - 1,
            valueLabel = { if (it.roundToInt() == 0) shortPause else "${it.roundToInt()} s" },
            onValueCommit = { viewModel.setSongGapSeconds(it.roundToInt()) },
            icon = settingsIconFor(stringResource(R.string.settings_song_gap)),
        )
    }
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

    SettingsSubheader(stringResource(R.string.settings_play_and_pause))
    SwitchRow(
        title = stringResource(R.string.settings_fade_on_pause),
        subtitle = stringResource(R.string.settings_fade_on_pause_help),
        checked = settings.fadeOnPause,
        onCheckedChange = viewModel::setFadeOnPause,
    )
    SwitchRow(
        title = stringResource(R.string.settings_play_on_headphones),
        subtitle = stringResource(R.string.settings_play_on_headphones_help),
        checked = settings.playOnHeadphones,
        onCheckedChange = viewModel::setPlayOnHeadphones,
    )
    SwitchRow(
        title = stringResource(R.string.settings_play_alongside),
        subtitle = stringResource(
            if (settings.playAlongsideApps) R.string.settings_play_alongside_on else R.string.settings_play_alongside_off,
        ),
        checked = settings.playAlongsideApps,
        onCheckedChange = viewModel::setPlayAlongsideApps,
    )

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
