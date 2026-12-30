package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiActionRow
import com.tanos.inami.designsystem.component.InamiChoiceRow
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiFoldRow
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomProviderHttpMethod
import com.tanos.inami.model.CustomProviderResponseFormat

@Composable
internal fun SourceWhatStep(draft: ProviderDraft, onChange: (ProviderDraft) -> Unit, onYourOwn: Boolean) {
    val haptic = LocalHapticController.current
    if (onYourOwn) {
        Notice(stringResource(R.string.settings_youre_on_your_own_here_inami_doesnt))
    }
    OutlinedTextField(
        value = draft.name,
        onValueChange = { onChange(draft.copy(name = it)) },
        label = { Text(stringResource(R.string.settings_name)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        SegmentedListHeader(stringResource(R.string.settings_provides))
        CustomProviderCategory.entries.forEachIndexed { index, category ->
            InamiChoiceRow(
                index = index,
                count = CustomProviderCategory.entries.size,
                title = category.label(),
                selected = category == draft.category,
                onClick = {
                    haptic.quickClick()
                    onChange(draft.withCategory(category))
                },
            )
        }
    }
}

@Composable
internal fun SourceWhereStep(
    draft: ProviderDraft,
    presets: List<ProviderPreset>,
    problem: String?,
    onChange: (ProviderDraft) -> Unit,
) {
    val fitting = remember(presets, draft.category) { presets.filter { it.category == draft.category } }
    if (fitting.isNotEmpty()) PresetRow(fitting) { onChange(draft.filledFrom(it)) }
    if (problem != null) Notice(problem)
    AddressField(draft, onChange)
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        SegmentedListHeader(stringResource(R.string.source_it_answers_with))
        val json = stringResource(R.string.source_json)
        val page = stringResource(R.string.source_web_page)
        val text = stringResource(R.string.source_plain_text)
        InamiConnectedChoiceGroup(
            options = CustomProviderResponseFormat.entries,
            selected = draft.format,
            onSelect = { onChange(draft.withFormat(it)) },
            label = {
                when (it) {
                    CustomProviderResponseFormat.JSON -> json
                    CustomProviderResponseFormat.HTML -> page
                    CustomProviderResponseFormat.TEXT -> text
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (draft.format == CustomProviderResponseFormat.TEXT) {
        Text(
            stringResource(R.string.settings_use_the_whole_response_lyrics_or_lrc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        AnswerFields(draft, onChange)
    }
    RequestOptions(draft, onChange)
}

@Composable
private fun PresetRow(presets: List<ProviderPreset>, onPick: (ProviderPreset) -> Unit) {
    val haptic = LocalHapticController.current
    var open by remember { mutableStateOf(false) }
    Box {
        InamiActionRow(
            index = 0,
            count = 1,
            title = stringResource(R.string.source_start_from_one_that_works),
            detail = stringResource(R.string.source_fills_everything_in),
            icon = Icons.Rounded.ContentCopy,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            onClick = { open = true },
        ) { Icon(Icons.Rounded.ChevronRight, contentDescription = null) }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            presets.forEach { preset ->
                InamiDropdownMenuItem(
                    text = preset.name,
                    onClick = {
                        haptic.quickClick()
                        open = false
                        onPick(preset)
                    },
                )
            }
        }
    }
}

@Composable
private fun AddressField(draft: ProviderDraft, onChange: (ProviderDraft) -> Unit) {
    val haptic = LocalHapticController.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = draft.url,
            onValueChange = { onChange(draft.copy(url = it)) },
            label = { Text(stringResource(R.string.source_web_address)) },
            placeholder = { Text("https://example.com/lyrics") },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.source_add),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            listOf("song", "artist", "album").forEach { part ->
                SuggestionChip(
                    onClick = {
                        haptic.quickClick()
                        onChange(draft.copy(url = draft.url.withPlaceholder(part)))
                    },
                    label = { Text(part) },
                )
            }
        }
    }
}

/** Adds the part as a search parameter, so the address stays valid without knowing how addresses are built. */
internal fun String.withPlaceholder(part: String): String {
    val address = trimEnd()
    return when {
        address.isEmpty() || address.endsWith('=') || address.endsWith('/') -> "$address{$part}"
        address.endsWith('?') || address.endsWith('&') -> "$address$part={$part}"
        '?' in address -> "$address&$part={$part}"
        else -> "$address?$part={$part}"
    }
}

@Composable
private fun AnswerFields(draft: ProviderDraft, onChange: (ProviderDraft) -> Unit) {
    val html = draft.format == CustomProviderResponseFormat.HTML
    Surface(shape = cardShapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.source_where_it_is, draft.category.label().lowercase()),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            Text(
                stringResource(if (html) R.string.settings_selectors_support_tags_classes_and else R.string.settings_paths_use_dot_notation_and_array_indexes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = draft.rootPath,
                onValueChange = { onChange(draft.copy(rootPath = it)) },
                label = { Text(stringResource(draft.rootLabel())) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            mappingFields(draft.category, draft.format).forEach { (key, label) ->
                OutlinedTextField(
                    value = draft.mappings[key].orEmpty(),
                    onValueChange = { onChange(draft.copy(mappings = draft.mappings + (key to it))) },
                    label = { Text(label) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (html) {
                    OutlinedTextField(
                        value = draft.attributes[key] ?: "text",
                        onValueChange = { onChange(draft.copy(attributes = draft.attributes + (key to it))) },
                        label = { Text(stringResource(R.string.settings_extract_for, label)) },
                        supportingText = { Text(stringResource(R.string.settings_use_text_or_an_attribute_such_as)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private fun ProviderDraft.rootLabel(): Int {
    val comments = category == CustomProviderCategory.COMMENTS
    return if (format == CustomProviderResponseFormat.HTML) {
        if (comments) R.string.settings_comment_item_selector else R.string.settings_result_item_selector
    } else {
        if (comments) R.string.settings_comments_array_path else R.string.settings_root_path_optional
    }
}

@Composable
private fun RequestOptions(draft: ProviderDraft, onChange: (ProviderDraft) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val count = if (open) 2 else 1
    val container = MaterialTheme.colorScheme.surfaceContainer
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        InamiFoldRow(
            index = 0,
            count = count,
            title = stringResource(R.string.source_request_options),
            detail = stringResource(R.string.source_headers_and_method),
            icon = Icons.Rounded.Http,
            open = open,
            onToggle = { open = !open },
            containerColor = container,
        )
        if (!open) return@Column
        SegmentedListItem(index = 1, count = count, containerColor = container) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                InamiConnectedChoiceGroup(
                    options = CustomProviderHttpMethod.entries,
                    selected = draft.method,
                    onSelect = { onChange(draft.copy(method = it)) },
                    label = { it.name },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (draft.method == CustomProviderHttpMethod.POST) {
                    OutlinedTextField(
                        value = draft.body,
                        onValueChange = { onChange(draft.copy(body = it)) },
                        label = { Text(stringResource(R.string.settings_json_request_body)) },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = draft.headers,
                    onValueChange = { onChange(draft.copy(headers = it)) },
                    label = { Text(stringResource(R.string.settings_headers)) },
                    supportingText = { Text(stringResource(R.string.settings_one_per_line_authorization_bearer_token)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun SourceTestStep(state: CustomProviderTestState) {
    val spoken = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when (state) {
        CustomProviderTestState.Idle -> Text(stringResource(R.string.source_not_tested_yet), style = MaterialTheme.typography.bodyLarge)
        CustomProviderTestState.Running -> Column(
            Modifier.fillMaxWidth().padding(vertical = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LoadingIndicator(Modifier.size(48.dp))
            Text(stringResource(R.string.source_asking), style = MaterialTheme.typography.bodyLarge, modifier = spoken)
        }
        is CustomProviderTestState.Success -> {
            Surface(shape = cardShapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer, modifier = spoken.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.settings_the_source_works), style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(state.summary, style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.settings_tested_with, state.song), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                state.values.forEachIndexed { index, (label, value) ->
                    SegmentedListItem(index = index, count = state.values.size) { InamiRowText(label, value) }
                }
            }
            ResponseSample(state.responseSample)
        }
        is CustomProviderTestState.Failure -> {
            Notice(state.message, title = stringResource(R.string.settings_the_source_didnt_answer))
            Text(
                stringResource(R.string.source_go_back_and_change),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ResponseSample(state.responseSample)
        }
    }
}

@Composable
private fun ResponseSample(sample: String?) {
    if (sample.isNullOrBlank()) return
    var open by rememberSaveable { mutableStateOf(false) }
    val count = if (open) 2 else 1
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        InamiFoldRow(
            index = 0,
            count = count,
            title = stringResource(R.string.source_what_it_sent),
            icon = Icons.Rounded.Code,
            open = open,
            onToggle = { open = !open },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        )
        if (open) {
            SegmentedListItem(index = 1, count = count) {
                Text(sample, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
private fun Notice(text: String, title: String? = null) {
    Surface(
        shape = cardShapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
