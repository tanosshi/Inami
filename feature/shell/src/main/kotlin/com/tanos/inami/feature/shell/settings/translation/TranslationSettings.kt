package com.tanos.inami.feature.shell.settings.translation

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.deviceLanguageCode
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.designsystem.health.FeatureLineContent
import com.tanos.inami.designsystem.health.FeatureLineText
import com.tanos.inami.feature.shell.settings.LanguagePickerDialog
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.languageDisplayName
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.feature.shell.settings.settingsLineSurface
import com.tanos.inami.feature.shell.settings.songinfo.CheckRow
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.effectiveTranslationProviders
import com.tanos.inami.provider.ui.LocalProviders

internal const val TARGET_LANGUAGE_TITLE = "Language to translate to"
internal const val TRANSLATORS_TITLE = "Translators"
internal const val ASK_OTHERS_TITLE = "Ask others if the first fails"

@Composable
internal fun TranslationSettings(settings: AppSettings, viewModel: SettingsViewModel) {
    val networking = settings.networking
    val haptic = LocalHapticController.current

    if (!networking.translationsEnabled && !networking.offlineMode) {
        FeatureLineContent(
            text = FeatureLineText("Online translations are off, so nothing here is translated", "Turn on"),
            modifier = settingsLineSurface(),
            paused = true,
        ) {
            haptic.toggleSwitch()
            viewModel.setTranslationsEnabled(true)
        }
    }
    LanguageRow(settings.translationTargetLanguage, viewModel::setTranslationTargetLanguage)

    SettingsSubheader("Translate by itself")
    SwitchRow(
        title = "Automatically translate lyrics",
        subtitle = "As soon as a song's lyrics are there",
        checked = settings.autoTranslateLyrics,
        onCheckedChange = viewModel::setAutoTranslateLyrics,
        feature = FeatureId.AUTO_TRANSLATE,
    )
    SwitchRow(
        title = "Automatically translate comments",
        subtitle = "As soon as you open them",
        checked = settings.autoTranslateComments,
        onCheckedChange = viewModel::setAutoTranslateComments,
        feature = FeatureId.AUTO_TRANSLATE_COMMENTS,
    )
    LibraryTranslationRows(settings.autoSaveTranslations)

    SettingsSubheader("In the player")
    SwitchRow(
        title = "Show translate icon on lyrics",
        subtitle = "A button in the corner of the lyrics",
        checked = settings.showTranslateIconOnLyrics,
        onCheckedChange = viewModel::setShowTranslateIconOnLyrics,
    )

    TranslationEngines(settings, viewModel)

    SettingsAdvancedSection(stateKey = "translation", titles = setOf("Online translations")) {
        SwitchRow(
            title = "Online translations",
            subtitle = "Off means Inami never sends lyrics or comments to a translator",
            checked = networking.translationsEnabled,
            onCheckedChange = viewModel::setTranslationsEnabled,
        )
    }
}

@Composable
private fun LanguageRow(code: String, onSelect: (String) -> Unit) {
    val deviceLanguage = deviceLanguageCode(LocalContext.current)
    var choosing by rememberSaveable { mutableStateOf(false) }
    SettingsNavigationRow(
        icon = settingsIconFor(TARGET_LANGUAGE_TITLE),
        title = TARGET_LANGUAGE_TITLE,
        subtitle = if (code.isBlank()) "${languageDisplayName(deviceLanguage)}, like your phone" else languageDisplayName(code),
        onClick = { choosing = true },
    )
    if (choosing) {
        LanguagePickerDialog(
            current = code,
            deviceLanguage = deviceLanguage,
            onSelect = {
                choosing = false
                onSelect(it)
            },
            onDismiss = { choosing = false },
        )
    }
}

/** One list instead of a chooser and an order: ticked engines are asked from top to bottom. */
@Composable
private fun TranslationEngines(settings: AppSettings, viewModel: SettingsViewModel) {
    val installed = LocalProviders.current.translationProviders
    val used = remember(settings.translationProviderOrder, settings.translationProvidersEnabled) {
        effectiveTranslationProviders(settings.translationProviderOrder, settings.translationProvidersEnabled)
    }
    val off = TranslationProvider.DEFAULT_ORDER.filter { it in installed && it !in used }
    var askMusixmatch by rememberSaveable { mutableStateOf(false) }

    SettingsSubheader(if (used.size > 1) "Translators, asked in this order" else TRANSLATORS_TITLE, searchTitle = TRANSLATORS_TITLE)
    UsedEngines(used, viewModel::setTranslationEngines)
    if (used.size > 1) {
        SwitchRow(
            title = ASK_OTHERS_TITLE,
            subtitle = if (settings.networking.singleTranslationEngine) "Only the top translator is asked" else "The next one steps in",
            checked = !settings.networking.singleTranslationEngine,
            onCheckedChange = { viewModel.setSingleTranslationEngine(!it) },
        )
    }
    if (used.isEmpty()) SettingsNote("Tick at least one translator to translate anything.", MaterialTheme.colorScheme.error)
    if (off.isNotEmpty()) {
        if (used.isNotEmpty()) SettingsSubheader("Off")
        off.forEach { engine ->
            key(engine) {
                CheckRow(
                    title = engine.label,
                    subtitle = engine.detail,
                    checked = false,
                    onToggle = {
                        if (engine == TranslationProvider.MUSIXMATCH) askMusixmatch = true else viewModel.setTranslationEngines(used + engine)
                    },
                )
            }
        }
    }

    if (askMusixmatch) {
        MusixmatchDialog(
            onDismiss = { askMusixmatch = false },
            onConfirm = {
                askMusixmatch = false
                viewModel.useMusixmatch(used + TranslationProvider.MUSIXMATCH)
            },
        )
    }
}

@Composable
private fun UsedEngines(used: List<TranslationProvider>, onChange: (List<TranslationProvider>) -> Unit) {
    val reorder = rememberReorderState()
    val haptic = LocalHapticController.current
    var rowHeightPx by remember { mutableFloatStateOf(1f) }
    used.forEachIndexed { index, engine ->
        key(engine) {
            CheckRow(
                title = engine.label,
                subtitle = engine.detail,
                checked = true,
                modifier = Modifier.reorderableRow(reorder, index).onSizeChanged { rowHeightPx = it.height.toFloat() },
                lifted = reorder.draggingIndex == index,
                onToggle = { onChange(used - engine) },
                trailing = {
                    if (used.size > 1) {
                        ReorderHandle(
                            state = reorder,
                            index = index,
                            count = used.size,
                            rowHeightPx = rowHeightPx,
                            onMove = { from, to ->
                                haptic.quickClick()
                                onChange(used.toMutableList().apply { add(to, removeAt(from)) })
                            },
                            touchPadding = 12.dp,
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun MusixmatchDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Use Musixmatch?") },
        text = { Text("It only translates lyrics it delivered itself, so this also adds it to your lyrics sources.") },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Keep off") }
        },
        confirmButton = {
            TextButton(onClick = { haptic.toggleSwitch(); onConfirm() }, shapes = ButtonDefaults.shapes()) { Text("Turn on") }
        },
    )
}

private val TranslationProvider.detail: String
    get() = when (this) {
        TranslationProvider.GOOGLE_GTX -> "Fast and reliable, no account needed"
        TranslationProvider.GOOGLE_CLIENTS5 -> "Another way to Google Translate, used by Chrome"
        TranslationProvider.MOZHI -> "Hides who is asking, and has several engines behind it"
        TranslationProvider.MYMEMORY -> "Made by a community, short lines only"
        TranslationProvider.MUSIXMATCH -> "Lyrics translated by people, where there are any"
    }
