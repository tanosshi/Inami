package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.AdaptiveSourceUi
import com.tanos.inami.feature.shell.settings.AdaptiveViewModel
import com.tanos.inami.feature.shell.settings.FallbackRowVisibility
import com.tanos.inami.feature.shell.settings.LocalSettingsSearchTargetTitle
import com.tanos.inami.feature.shell.settings.ParallelFallbacksRow
import com.tanos.inami.feature.shell.settings.SettingsActionRow
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.StreamFallbackStatus
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.settingsCategoryIcon
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.StreamFallbackSource
import com.tanos.inami.model.StreamingFallbackSettings

/** What Inami does when an online song fails: look elsewhere, then skip. The single sources are for people who know them. */
@Composable
internal fun FallbackSettings(
    settings: AppSettings,
    onOpenSources: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val fallbacks = settings.streamingFallbacks
    val hasSource = settings.streamingEnabled || settings.soundCloudSearchEnabled
    val target = LocalSettingsSearchTargetTitle.current
    if (!hasSource) {
        SettingsActionRow(
            title = stringResource(R.string.settings_no_online_source_is_on),
            subtitle = stringResource(R.string.settings_these_start_to_matter_once_youtube_or),
            actionLabel = stringResource(R.string.settings_choose),
            onClick = onOpenSources,
            icon = settingsCategoryIcon(SettingsCategory.PROVIDERS),
        )
    }
    SwitchRow(
        title = stringResource(R.string.settings_try_other_sources),
        subtitle = stringResource(R.string.settings_look_for_the_same_song_elsewhere_when),
        checked = fallbacks.enabled,
        onCheckedChange = { on -> viewModel.updateStreamingFallbacks { it.copy(enabled = on) } },
    )
    SwitchRow(
        title = stringResource(R.string.settings_skip_songs_that_cant_play),
        subtitle = stringResource(R.string.settings_go_on_with_the_queue_instead_of),
        checked = fallbacks.skipUnplayable,
        onCheckedChange = { on -> viewModel.updateStreamingFallbacks { it.copy(skipUnplayable = on) } },
    )
    val titles = remember(settings.streamingEnabled, settings.soundCloudSearchEnabled) {
        buildSet {
            if (settings.streamingEnabled) addAll(YouTubeFallbackTitles)
            if (settings.streamingEnabled && settings.soundCloudSearchEnabled) add(YOUTUBE_FOR_SOUNDCLOUD)
        }
    }
    // A search result has to lead to its row, even while the main switch keeps the rows away.
    SettingsRevealedRows(visible = titles.isNotEmpty() && (fallbacks.enabled || target in titles)) {
        SettingsAdvancedSection(stateKey = "fallbacks", titles = titles) {
            SourceRows(settings, fallbacks, viewModel::updateStreamingFallbacks)
        }
    }
}

@Composable
private fun SourceRows(
    settings: AppSettings,
    fallbacks: StreamingFallbackSettings,
    onChange: ((StreamingFallbackSettings) -> StreamingFallbackSettings) -> Unit,
) {
    val adaptive = hiltViewModel<AdaptiveViewModel>()
    val adaptiveUi by adaptive.ui.collectAsStateWithLifecycle()
    val busy = adaptiveUi?.busy.orEmpty()
    val watched = remember(adaptiveUi?.sourceAreas) {
        adaptiveUi?.sourceAreas?.firstOrNull { it.area == StreamFallbackSource.AREA }?.sources.orEmpty().associateBy { it.name }
    }

    @Composable
    fun source(name: String, title: String, subtitle: String, checked: Boolean, set: StreamingFallbackSettings.(Boolean) -> StreamingFallbackSettings) {
        val state: AdaptiveSourceUi? = watched[name]
        Column {
            SwitchRow(
                title = title,
                subtitle = subtitle,
                checked = checked,
                enabled = fallbacks.enabled,
                onCheckedChange = { on -> onChange { it.set(on) } },
            )
            StreamFallbackStatus(
                source = state,
                busy = state != null && state.key in busy,
                onAlwaysUse = { state?.let { adaptive.restoreSource(it, keepOn = true) } },
            )
        }
    }

    if (settings.streamingEnabled) {
        source(
            name = StreamFallbackSource.ALTERNATE_CLIENT,
            title = stringResource(R.string.settings_alternate_youtube_client),
            subtitle = stringResource(R.string.settings_starts_faster_and_skips_the_bot_check),
            checked = fallbacks.directClientFallback,
        ) { copy(directClientFallback = it) }
        SwitchRow(
            title = stringResource(R.string.settings_youtube_music_search_fallback),
            subtitle = stringResource(R.string.settings_repeats_a_refused_search_on_youtube_music),
            checked = fallbacks.youTubeMusicSearchFallback,
            enabled = fallbacks.enabled,
            onCheckedChange = { on -> onChange { it.copy(youTubeMusicSearchFallback = on) } },
        )
        source(
            name = StreamFallbackSource.SOUNDCLOUD,
            title = stringResource(R.string.settings_soundcloud_fallback),
            subtitle = stringResource(R.string.settings_only_uploads_with_the_same_title_artist),
            checked = fallbacks.soundCloudFallback,
        ) { copy(soundCloudFallback = it) }
        source(
            name = StreamFallbackSource.INVIDIOUS,
            title = stringResource(R.string.settings_invidious_fallback),
            subtitle = stringResource(R.string.settings_hides_your_address_from_youtube_the),
            checked = fallbacks.invidiousFallback,
        ) { copy(invidiousFallback = it) }
        FallbackRowVisibility(fallbacks.enabled && fallbacks.invidiousFallback) {
            InvidiousInstancesField(
                value = fallbacks.invidiousInstances,
                onValueChange = { instances -> onChange { it.copy(invidiousInstances = instances) } },
            )
        }
    }
    if (settings.streamingEnabled && settings.soundCloudSearchEnabled) {
        source(
            name = StreamFallbackSource.YOUTUBE,
            title = YOUTUBE_FOR_SOUNDCLOUD,
            subtitle = stringResource(R.string.settings_finds_the_song_on_youtube_when_soundcloud),
            checked = fallbacks.youTubeFallbackForSoundCloud,
        ) { copy(youTubeFallbackForSoundCloud = it) }
    }
    if (settings.streamingEnabled) {
        FallbackRowVisibility(fallbacks.enabled) {
            ParallelFallbacksRow(
                value = fallbacks.parallelFallbacks,
                onValueChange = { count -> onChange { it.copy(parallelFallbacks = count) } },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InvidiousInstancesField(value: String, onValueChange: (String) -> Unit) {
    val haptic = LocalHapticController.current
    var draft by remember(value) { mutableStateOf(value) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            leadingIcon = { Icon(Icons.Filled.Cloud, contentDescription = null) },
            modifier = Modifier.weight(1f),
            label = { Text(stringResource(R.string.settings_invidious_instances)) },
            supportingText = { Text(stringResource(R.string.settings_comma_or_line_separated_empty_uses_the)) },
            minLines = 1,
            maxLines = 4,
        )
        TextButton(
            onClick = {
                haptic.quickClick()
                onValueChange(draft.trim())
            },
            enabled = draft.trim() != value,
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.settings_apply)) }
    }
}

private const val YOUTUBE_FOR_SOUNDCLOUD = "YouTube fallback for SoundCloud"

private val YouTubeFallbackTitles = listOf(
    "Alternate YouTube client",
    "YouTube Music search fallback",
    "SoundCloud fallback",
    "Invidious fallback",
    "Parallel fallbacks",
)
