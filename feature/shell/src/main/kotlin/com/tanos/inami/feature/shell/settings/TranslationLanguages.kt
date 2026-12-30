package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiChoiceRow
import com.tanos.inami.designsystem.LocalHapticController
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

@Composable
internal fun LanguagePickerSheet(
    current: String,
    deviceLanguage: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(query) { filterLanguages(query) }
    val offset = if (query.isBlank()) 1 else 0

    InamiSheet(title = "Translate to", onDismiss = onDismiss, scrollable = false) {
        InamiSearchField(query, { query = it }, "Search languages")
        if (filtered.isEmpty()) {
            InamiEmptyState("No language matches", icon = Icons.Rounded.SearchOff, compact = true)
            return@InamiSheet
        }
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            if (offset == 1) {
                item(key = "system-default") {
                    LanguageRow("System default", languageDisplayName(deviceLanguage), 0, filtered.size + 1, current.isBlank()) {
                        haptic.quickClick()
                        onSelect("")
                    }
                }
            }
            itemsIndexed(filtered, key = { _, language -> language.code }) { index, language ->
                LanguageRow(language.name, null, index + offset, filtered.size + offset, current == language.code) {
                    haptic.quickClick()
                    onSelect(language.code)
                }
            }
        }
    }
}

@Composable
private fun LanguageRow(name: String, detail: String?, index: Int, count: Int, selected: Boolean, onClick: () -> Unit) {
    InamiChoiceRow(index = index, count = count, title = name, selected = selected, onClick = onClick, detail = detail) {
        if (selected) Icon(Icons.Rounded.Check, contentDescription = null)
    }
}

internal data class TranslationLanguage(val code: String, val name: String)

/** Curated ISO 639-1 targets covering what the keyless endpoints all support. */
internal val TRANSLATION_LANGUAGES: List<TranslationLanguage> = listOf(
    TranslationLanguage("en", "English"),
    TranslationLanguage("ja", "Japanese"),
    TranslationLanguage("ko", "Korean"),
    TranslationLanguage("zh", "Chinese"),
    TranslationLanguage("es", "Spanish"),
    TranslationLanguage("fr", "French"),
    TranslationLanguage("de", "German"),
    TranslationLanguage("it", "Italian"),
    TranslationLanguage("pt", "Portuguese"),
    TranslationLanguage("ru", "Russian"),
    TranslationLanguage("nl", "Dutch"),
    TranslationLanguage("pl", "Polish"),
    TranslationLanguage("sv", "Swedish"),
    TranslationLanguage("no", "Norwegian"),
    TranslationLanguage("da", "Danish"),
    TranslationLanguage("fi", "Finnish"),
    TranslationLanguage("is", "Icelandic"),
    TranslationLanguage("cs", "Czech"),
    TranslationLanguage("sk", "Slovak"),
    TranslationLanguage("sl", "Slovenian"),
    TranslationLanguage("hr", "Croatian"),
    TranslationLanguage("sr", "Serbian"),
    TranslationLanguage("bg", "Bulgarian"),
    TranslationLanguage("ro", "Romanian"),
    TranslationLanguage("hu", "Hungarian"),
    TranslationLanguage("el", "Greek"),
    TranslationLanguage("tr", "Turkish"),
    TranslationLanguage("uk", "Ukrainian"),
    TranslationLanguage("be", "Belarusian"),
    TranslationLanguage("lt", "Lithuanian"),
    TranslationLanguage("lv", "Latvian"),
    TranslationLanguage("et", "Estonian"),
    TranslationLanguage("ar", "Arabic"),
    TranslationLanguage("he", "Hebrew"),
    TranslationLanguage("fa", "Persian"),
    TranslationLanguage("hi", "Hindi"),
    TranslationLanguage("bn", "Bengali"),
    TranslationLanguage("ta", "Tamil"),
    TranslationLanguage("te", "Telugu"),
    TranslationLanguage("ur", "Urdu"),
    TranslationLanguage("th", "Thai"),
    TranslationLanguage("vi", "Vietnamese"),
    TranslationLanguage("id", "Indonesian"),
    TranslationLanguage("ms", "Malay"),
    TranslationLanguage("fil", "Filipino"),
    TranslationLanguage("ca", "Catalan"),
    TranslationLanguage("eu", "Basque"),
    TranslationLanguage("gl", "Galician"),
    TranslationLanguage("af", "Afrikaans"),
    TranslationLanguage("sw", "Swahili"),
)

internal fun languageDisplayName(code: String): String {
    if (code.isBlank()) return "English"
    TRANSLATION_LANGUAGES.firstOrNull { it.code.equals(code, ignoreCase = true) }
        ?.let { return it.name }
    return code.uppercase()
}

/** Prefix matches on name or code rank before contains matches; case-insensitive. */
internal fun filterLanguages(
    query: String,
    languages: List<TranslationLanguage> = TRANSLATION_LANGUAGES,
): List<TranslationLanguage> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return languages
    val prefix = languages.filter {
        it.name.startsWith(trimmed, ignoreCase = true) ||
            it.code.startsWith(trimmed, ignoreCase = true)
    }
    val contains = languages.filter {
        it !in prefix && it.name.contains(trimmed, ignoreCase = true)
    }
    return prefix + contains
}
