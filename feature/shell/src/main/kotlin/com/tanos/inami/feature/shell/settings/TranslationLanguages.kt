package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.theme.cardShapes

@Composable
internal fun LanguagePickerDialog(
    current: String,
    deviceLanguage: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = filterLanguages(query)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Language to translate to") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search languages") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                    if (query.isBlank()) {
                        item(key = "system-default") {
                            LanguageRow(
                                name = "System default",
                                detail = languageDisplayName(deviceLanguage),
                                selected = current.isBlank(),
                                onClick = { onSelect("") },
                            )
                        }
                    }
                    items(filtered, key = { it.code }) { language ->
                        LanguageRow(
                            name = language.name,
                            detail = language.code.uppercase(),
                            selected = current == language.code,
                            onClick = { onSelect(language.code) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@Composable
private fun LanguageRow(
    name: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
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
