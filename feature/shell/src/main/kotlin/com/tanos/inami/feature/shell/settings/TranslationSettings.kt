package com.tanos.inami.feature.shell.settings

import com.tanos.inami.model.FeatureId
import androidx.compose.material3.LinearWavyProgressIndicator
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.data.TranslationBatchState
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.effectiveTranslationProviders
import kotlin.math.roundToInt

@Composable
internal fun TranslationSettingsSection(
    settings: AppSettings,
    deviceLanguage: String,
    onProviderToggle: (TranslationProvider, Boolean) -> Unit,
    onConfirmMusixmatch: () -> Unit,
    onOrderChange: (List<TranslationProvider>) -> Unit,
    onTargetLanguageChange: (String) -> Unit,
    onAutoTranslateChange: (Boolean) -> Unit,
    onAutoTranslateCommentsChange: (Boolean) -> Unit,
    onAutoSaveChange: (Boolean) -> Unit,
    onSaveAll: () -> Unit,
    batchState: TranslationBatchState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onShowIconChange: (Boolean) -> Unit,
    onOnlineTranslationsChange: (Boolean) -> Unit,
    onSingleEngineChange: (Boolean) -> Unit,
) {
    var showMusixmatchDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showProvidersDialog by remember { mutableStateOf(false) }
    val enabled = settings.translationProvidersEnabled
    val order = settings.translationProviderOrder
    val effective = effectiveTranslationProviders(order, enabled)
    val networking = settings.networking
    val online = !networking.offlineMode

    SwitchRow(
        title = "Online translations",
        subtitle = if (online) "Translate lyrics and comments online" else "Off while offline mode is on",
        checked = networking.translationsEnabled,
        enabled = online,
        onCheckedChange = onOnlineTranslationsChange,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { showProvidersDialog = true }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsRowIcon(title = "Translation engines")
        Column(Modifier.weight(1f)) {
            Text("Translation engines", style = MaterialTheme.typography.bodyLarge)
            Text(
                text = if (enabled.isEmpty()) {
                    "Tap to enable at least one engine"
                } else {
                    enabled.joinToString { it.label }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled.isEmpty()) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = if (enabled.isEmpty()) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ) {
            Text(
                text = "${enabled.size}",
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled.isEmpty()) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }

    AnimatedVisibility(
        visible = effective.size >= 2,
        enter = fadeIn(InamiMotion.current.fadeThroughEnter()) +
            expandVertically(InamiMotion.current.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(InamiMotion.current.effects()) +
            shrinkVertically(InamiMotion.current.spatial(), shrinkTowards = Alignment.Top),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Provider priority", style = MaterialTheme.typography.titleSmall)
            Text(
                "Drag to reorder. The top result is used.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ProviderPriorityBox(
                providers = effective,
                onOrderChange = { reordered ->
                    // Keep disabled providers in the stored order, after the enabled ones.
                    onOrderChange(reordered + order.filter { it !in enabled })
                },
            )
        }
    }
    SwitchRow(
        title = "Use one translation engine",
        subtitle = "Only ask the top engine",
        checked = networking.singleTranslationEngine,
        enabled = online && networking.translationsEnabled,
        onCheckedChange = onSingleEngineChange,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { showLanguageDialog = true }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsRowIcon(title = "Language to translate to")
        Column(Modifier.weight(1f)) {
            Text("Language to translate to", style = MaterialTheme.typography.bodyLarge)
            AnimatedContent(
                targetState = settings.translationTargetLanguage,
                transitionSpec = fadeThroughSpec(),
                label = "translationLanguageDescription",
            ) { code ->
                Text(
                    text = if (code.isBlank()) {
                        "Following device language (${languageDisplayName(deviceLanguage)})"
                    } else {
                        languageDisplayName(code)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AnimatedContent(
            targetState = settings.translationTargetLanguage,
            transitionSpec = fadeThroughSpec(),
            label = "translationLanguageChip",
        ) { code ->
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = if (code.isBlank()) "AUTO" else code.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }

    SwitchRow(
        title = "Automatically translate lyrics",
        subtitle = "When lyrics load",
        checked = settings.autoTranslateLyrics,
        onCheckedChange = onAutoTranslateChange,
        feature = FeatureId.AUTO_TRANSLATE,
    )
    SwitchRow(
        title = "Automatically translate comments",
        subtitle = "When comments load",
        checked = settings.autoTranslateComments,
        onCheckedChange = onAutoTranslateCommentsChange,
        feature = FeatureId.AUTO_TRANSLATE_COMMENTS,
    )
    SwitchRow(
        title = "Auto save translations",
        subtitle = "Translate every song in the background",
        checked = settings.autoSaveTranslations,
        onCheckedChange = onAutoSaveChange,
        feature = FeatureId.SAVE_TRANSLATIONS,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsRowIcon(title = "Save all song translations now")
        Column(Modifier.weight(1f)) {
            Text("Save all song translations now", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Translate all lyrics now",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            onClick = if (batchState is TranslationBatchState.Failed) onRetry else onSaveAll,
            enabled = effective.isNotEmpty() && batchState !is TranslationBatchState.Running,
            shapes = ButtonDefaults.shapes(),
        ) { Text(if (batchState is TranslationBatchState.Failed) "Retry" else "Save all") }
    }
    when (batchState) {
        TranslationBatchState.Idle -> Unit
        TranslationBatchState.Cancelled -> Text("Translation cancelled", color = MaterialTheme.colorScheme.onSurfaceVariant)
        is TranslationBatchState.Running -> {
            LinearWavyProgressIndicator(
                progress = { batchState.completed.toFloat() / batchState.total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${batchState.completed}/${batchState.total} · ${batchState.currentTitle}",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            }
        }
        is TranslationBatchState.Completed -> Text(
            "${batchState.translated} translated · ${batchState.skipped} current · ${batchState.failed} failed",
            color = if (batchState.failed > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        is TranslationBatchState.Failed -> Text(
            batchState.message,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    SwitchRow(
        title = "Show translate icon on lyrics",
        subtitle = "Button in the lyrics corner",
        checked = settings.showTranslateIconOnLyrics,
        onCheckedChange = onShowIconChange,
    )

    if (showProvidersDialog) {
        TranslationProvidersDialog(
            enabled = enabled,
            onToggle = { provider, checked ->
                if (provider == TranslationProvider.MUSIXMATCH && checked) {
                    showMusixmatchDialog = true
                } else {
                    onProviderToggle(provider, checked)
                }
            },
            onDismiss = { showProvidersDialog = false },
        )
    }

    if (showMusixmatchDialog) {
        AlertDialog(
            onDismissRequest = { showMusixmatchDialog = false },
            title = { Text("Enable Musixmatch?") },
            text = {
                Text(
                    "This also turns on Musixmatch lyrics in the enricher.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMusixmatchDialog = false
                        onConfirmMusixmatch()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Enable") }
            },
            dismissButton = {
                TextButton(onClick = { showMusixmatchDialog = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            current = settings.translationTargetLanguage,
            deviceLanguage = deviceLanguage,
            onSelect = { code ->
                showLanguageDialog = false
                onTargetLanguageChange(code)
            },
            onDismiss = { showLanguageDialog = false },
        )
    }
}

@Composable
private fun TranslationProvidersDialog(
    enabled: Set<TranslationProvider>,
    onToggle: (TranslationProvider, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Translation engines") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TranslationProvider.DEFAULT_ORDER.filter { it in LocalProviders.current.translationProviders }.forEach { provider ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { onToggle(provider, provider !in enabled) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(
                            checked = provider in enabled,
                            onCheckedChange = null,
                        )
                        Column {
                            Text(provider.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                translationProviderSubtitle(provider),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Close") }
        },
    )
}

private fun translationProviderSubtitle(provider: TranslationProvider): String = when (provider) {
    TranslationProvider.GOOGLE_GTX -> "Fast and reliable, no account needed."
    TranslationProvider.GOOGLE_CLIENTS5 -> "Alternative Google endpoint used by Chrome."
    TranslationProvider.MOZHI -> "Privacy-friendly proxy with engine fallback."
    TranslationProvider.MYMEMORY -> "Community translation memory, short lines only."
    TranslationProvider.MUSIXMATCH -> "Human-made lyric translations when available."
}

/**
 * Plain-Column drag reorder: rows are uniform height, so the drop target is just the
 * drag offset divided by the row height.
 */
internal fun computeReorderTarget(
    draggingIndex: Int,
    dragOffsetY: Float,
    rowHeightPx: Float,
    count: Int,
): Int {
    if (rowHeightPx <= 0f || count <= 0) return draggingIndex
    val shift = (dragOffsetY / rowHeightPx).roundToInt()
    return (draggingIndex + shift).coerceIn(0, count - 1)
}

@Composable
private fun ProviderPriorityBox(
    providers: List<TranslationProvider>,
    onOrderChange: (List<TranslationProvider>) -> Unit,
) {
    // Local working copy so rows swap live while dragging; committed on drop.
    var localOrder by remember(providers) { mutableStateOf(providers) }
    var draggingIndex by remember(providers) { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var rowHeightPx by remember { mutableFloatStateOf(0f) }
    val haptic = LocalHapticController.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 4.dp)
            .animateContentSize(InamiMotion.current.spatial()),
    ) {
        localOrder.forEachIndexed { index, provider ->
            key(provider) {
                val isDragging = index == draggingIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffsetY else 0f
                            shadowElevation = if (isDragging) 12f else 0f
                        }
                        .background(
                            if (isDragging) {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                        )
                        .onSizeChanged { rowHeightPx = it.height.toFloat() }
                        .pointerInput(provider, localOrder.size) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingIndex = localOrder.indexOf(provider)
                                    dragOffsetY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetY += dragAmount.y
                                    val from = draggingIndex
                                    if (from < 0) return@detectDragGesturesAfterLongPress
                                    val target = computeReorderTarget(
                                        draggingIndex = from,
                                        dragOffsetY = dragOffsetY,
                                        rowHeightPx = rowHeightPx,
                                        count = localOrder.size,
                                    )
                                    if (target != from) {
                                        val mutable = localOrder.toMutableList()
                                        mutable.add(target, mutable.removeAt(from))
                                        localOrder = mutable
                                        haptic.infiniteScrollTick()
                                        dragOffsetY -= (target - from) * rowHeightPx
                                        draggingIndex = target
                                    }
                                },
                                onDragEnd = {
                                    draggingIndex = -1
                                    dragOffsetY = 0f
                                    onOrderChange(localOrder)
                                },
                                onDragCancel = {
                                    draggingIndex = -1
                                    dragOffsetY = 0f
                                    localOrder = providers
                                },
                            )
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = provider.label,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Filled.DragHandle,
                        contentDescription = "Reorder ${provider.label}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguagePickerDialog(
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
                    placeholder = { Text("Search languages") },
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
            .clip(MaterialTheme.shapes.medium)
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
