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
import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.health.FeatureLine
import com.tanos.inami.designsystem.health.LocalFeatureHealth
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
        title = "Sing along",
        subtitle = "Lyrics follow the song. Lyrics that come with your files always work, even offline.",
        modifier = modifier,
    ) {
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 2,
                icon = Icons.Rounded.CloudDownload,
                title = "Look for lyrics online",
                description = "A source you pick is sent the title and artist of the song.",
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
                title = "Word by word",
                description = "Highlights each word as it is sung, when the lyrics have the timing for it.",
                checked = settings.wordSyncedLyrics,
                onCheckedChange = viewModel::setWordSyncedLyrics,
            )
        }
        SetupGroupTitle("Translation")
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 2,
                icon = Icons.Rounded.GTranslate,
                title = "Translate lyrics",
                description = "Shows a translation under lyrics in another language.",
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
                onClickLabel = "Change the language",
                contentPadding = SetupRowPadding,
            ) {
                SetupIconBadge(Icons.Rounded.Language)
                Column(Modifier.weight(1f)) {
                    Text("Translate into", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (settings.translationTargetLanguage.isBlank()) {
                            "${languageDisplayName(deviceLanguage)}, like this phone"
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
