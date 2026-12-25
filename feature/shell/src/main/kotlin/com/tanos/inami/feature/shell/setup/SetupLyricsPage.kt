package com.tanos.inami.feature.shell.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.GTranslate
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.health.FeatureLine
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.LanguagePickerDialog
import com.tanos.inami.feature.shell.settings.languageDisplayName
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.LyricsSource
import java.util.Locale

@Composable
internal fun SetupLyricsPage(settings: AppSettings, viewModel: SetupViewModel, modifier: Modifier = Modifier) {
    val health = LocalFeatureHealth.current
    val haptic = LocalHapticController.current
    val deviceLanguage = remember { Locale.getDefault().language }
    var picking by rememberSaveable { mutableStateOf(false) }
    val online = settings.lyricsSource == LyricsSource.PREFER_ONLINE || settings.lyricsSource == LyricsSource.PREFER_LOCAL

    SetupPageLayout(
        page = SetupPage.LYRICS,
        title = stringResource(R.string.setup_sing_along),
        subtitle = stringResource(R.string.setup_lyrics_follow_the_song_lyrics_that_come),
        modifier = modifier,
    ) {
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 2,
                icon = Icons.Rounded.CloudDownload,
                title = stringResource(R.string.setup_look_for_lyrics_online),
                description = stringResource(R.string.setup_a_source_you_pick_is_sent_the),
                checked = online,
                onCheckedChange = { on ->
                    health.toggle(FeatureId.ONLINE_LYRICS, on) {
                        viewModel.setLyricsSource(if (on) LyricsSource.PREFER_ONLINE else LyricsSource.LOCAL_ONLY)
                    }
                },
            )
            FeatureLine(FeatureId.ONLINE_LYRICS)
            SetupSwitchItem(
                index = 1,
                count = 2,
                icon = Icons.Rounded.Mic,
                title = stringResource(R.string.shell_word_by_word),
                description = stringResource(R.string.setup_highlights_each_word_as_it_is_sung),
                checked = settings.wordSyncedLyrics,
                onCheckedChange = viewModel::setWordSyncedLyrics,
            )
        }
        SetupGroupTitle(stringResource(R.string.shell_translation))
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 2,
                icon = Icons.Rounded.GTranslate,
                title = stringResource(R.string.setup_translate_lyrics),
                description = stringResource(R.string.setup_shows_a_translation_under_lyrics_in),
                checked = settings.autoTranslateLyrics,
                onCheckedChange = { on -> health.toggle(FeatureId.AUTO_TRANSLATE, on) { viewModel.setAutoTranslate(on) } },
            )
            FeatureLine(FeatureId.AUTO_TRANSLATE)
            SegmentedListItem(
                index = 1,
                count = 2,
                onClick = {
                    haptic.quickClick()
                    picking = true
                },
                onClickLabel = stringResource(R.string.setup_change_the_language),
                contentPadding = SetupRowPadding,
            ) {
                SetupIconBadge(Icons.Rounded.Language)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.setup_translate_into), style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (settings.translationTargetLanguage.isBlank()) {
                            stringResource(R.string.setup_like_this_phone, languageDisplayName(deviceLanguage))
                        } else {
                            languageDisplayName(settings.translationTargetLanguage)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (picking) {
        LanguagePickerDialog(
            current = settings.translationTargetLanguage,
            deviceLanguage = deviceLanguage,
            onSelect = { code ->
                picking = false
                viewModel.setTranslationLanguage(code)
            },
            onDismiss = { picking = false },
        )
    }
}
