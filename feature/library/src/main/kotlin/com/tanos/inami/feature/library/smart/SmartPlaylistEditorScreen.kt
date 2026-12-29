package com.tanos.inami.feature.library.smart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiMenuDefaults
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource

@Composable
fun SmartPlaylistEditorScreen(
    smartPlaylistId: Long?,
    onNavigateUp: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SmartPlaylistViewModel = hiltViewModel(),
) {
    LaunchedEffect(smartPlaylistId) { viewModel.load(smartPlaylistId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()

    SmartPlaylistEditorContent(
        smartPlaylistId = smartPlaylistId,
        state = state,
        preview = preview,
        onNavigateUp = onNavigateUp,
        onDelete = { viewModel.delete(onSaved) },
        onSetName = viewModel::setName,
        onSetCombine = viewModel::setCombine,
        onUpdateField = viewModel::updateField,
        onUpdateOp = viewModel::updateOp,
        onUpdateValue = viewModel::updateValue,
        onRemoveRule = viewModel::removeRule,
        onAddRule = viewModel::addRule,
        onSave = { viewModel.save(onSaved) },
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmartPlaylistEditorContent(
    smartPlaylistId: Long?,
    state: SmartEditorState,
    preview: List<Song>,
    onNavigateUp: () -> Unit,
    onDelete: () -> Unit,
    onSetName: (String) -> Unit,
    onSetCombine: (RuleCombine) -> Unit,
    onUpdateField: (Int, RuleField) -> Unit,
    onUpdateOp: (Int, RuleOp) -> Unit,
    onUpdateValue: (Int, Int, String) -> Unit,
    onRemoveRule: (Int) -> Unit,
    onAddRule: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = if (smartPlaylistId == null) "New smart playlist" else "Edit smart playlist",
                onNavigateUp = onNavigateUp,
                actions = {
                    if (smartPlaylistId != null) {
                        InamiTooltip("Delete") {
                            IconButton(onClick = { haptic.quickClick(); onDelete() }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete")
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            OutlinedTextField(
                value = state.name,
                onValueChange = onSetName,
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )

            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Match", modifier = Modifier.padding(top = 8.dp))
                FilterChip(
                    shape = cardShapes.extraLargeIncreased,
                    selected = state.ruleSet.combine == RuleCombine.ALL,
                    onClick = { haptic.quickClick(); onSetCombine(RuleCombine.ALL) },
                    label = { Text("All") },
                )
                FilterChip(
                    shape = cardShapes.extraLargeIncreased,
                    selected = state.ruleSet.combine == RuleCombine.ANY,
                    onClick = { haptic.quickClick(); onSetCombine(RuleCombine.ANY) },
                    label = { Text("Any") },
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(state.ruleSet.rules) { index, rule ->
                    RuleRow(
                        rule = rule,
                        onFieldChange = { onUpdateField(index, it) },
                        onOpChange = { onUpdateOp(index, it) },
                        onValueChange = { vi, v -> onUpdateValue(index, vi, v) },
                        onRemove = { onRemoveRule(index) },
                    )
                }
                item {
                    OutlinedButton(onClick = { haptic.quickClick(); onAddRule() }, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text("  Add rule")
                    }
                }
            }

            if (state.validationError != null) {
                Text(
                    text = state.validationError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${preview.size} matching tracks",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Button(onClick = { haptic.successPulse(); onSave() }, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Save, contentDescription = null)
                    Text("  Save")
                }
            }
        }
    }
}

@Composable
private fun RuleRow(
    rule: SmartPlaylistRule,
    onFieldChange: (RuleField) -> Unit,
    onOpChange: (RuleOp) -> Unit,
    onValueChange: (Int, String) -> Unit,
    onRemove: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EnumDropdown(
                    label = "Field",
                    options = SelectableFields,
                    selected = rule.field,
                    optionLabel = { it.label() },
                    onSelect = onFieldChange,
                    modifier = Modifier.weight(1f),
                )
                EnumDropdown(
                    label = "Op",
                    options = rule.field.supportedOps.ifEmpty { listOf(rule.op) },
                    selected = rule.op,
                    optionLabel = { it.label(rule.field) },
                    onSelect = onOpChange,
                    modifier = Modifier.weight(1f),
                )
                InamiTooltip("Remove rule") {
                    IconButton(onClick = { haptic.quickClick(); onRemove() }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove rule")
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rule.values.getOrElse(0) { "" },
                    onValueChange = { onValueChange(0, it) },
                    label = { Text(rule.valueLabel()) },
                    singleLine = true,
                    keyboardOptions = rule.field.keyboardOptions(),
                    modifier = Modifier.weight(1f),
                )
                if (rule.op == RuleOp.BETWEEN) {
                    OutlinedTextField(
                        value = rule.values.getOrElse(1) { "" },
                        onValueChange = { onValueChange(1, it) },
                        label = { Text("To") },
                        singleLine = true,
                        keyboardOptions = rule.field.keyboardOptions(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (!rule.field.isSupported) {
                Text(
                    text = "Songs have no rating, so this rule matches nothing. Pick another field or remove it.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> EnumDropdown(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = optionLabel(selected),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).width(160.dp),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = InamiMenuDefaults.shape,
            containerColor = InamiMenuDefaults.containerColor,
        ) {
            options.forEach { option ->
                InamiDropdownMenuItem(
                    text = optionLabel(option),
                    selected = option == selected,
                    onClick = {
                        haptic.quickClick()
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

private fun RuleField.label(): String = when (this) {
    RuleField.GENRE -> "Genre"
    RuleField.PLAY_COUNT -> "Play count"
    RuleField.DATE_ADDED -> "Date added"
    RuleField.RATING -> "Rating"
    RuleField.ARTIST -> "Artist"
    RuleField.YEAR -> "Year"
    RuleField.LAST_PLAYED -> "Last played"
}

private val SelectableFields = RuleField.entries.filter { it.isSupported }

private fun SmartPlaylistRule.valueLabel(): String = when {
    op == RuleOp.BETWEEN -> "From"
    field.isAge -> "Days"
    else -> "Value"
}

private fun RuleOp.label(field: RuleField): String = when {
    field.isAge && this == RuleOp.GT -> "more than N days ago"
    field.isAge && this == RuleOp.IN_LAST_DAYS -> "in the last N days"
    else -> label()
}

private fun RuleOp.label(): String = when (this) {
    RuleOp.EQ -> "is"
    RuleOp.NEQ -> "is not"
    RuleOp.CONTAINS -> "contains"
    RuleOp.GT -> ">"
    RuleOp.LT -> "<"
    RuleOp.BETWEEN -> "between"
    RuleOp.IN_LAST_DAYS -> "in last N days"
}

private fun RuleField.keyboardOptions() = when (this) {
    RuleField.PLAY_COUNT, RuleField.YEAR, RuleField.RATING, RuleField.DATE_ADDED, RuleField.LAST_PLAYED ->
        androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number)
    RuleField.GENRE, RuleField.ARTIST ->
        androidx.compose.foundation.text.KeyboardOptions.Default
}

@Preview(showBackground = true)
@Composable
private fun SmartPlaylistEditorPreview() {
    val sampleRules = SmartPlaylistRuleSet(
        combine = RuleCombine.ALL,
        rules = listOf(
            SmartPlaylistRule(RuleField.GENRE, RuleOp.EQ, listOf("K-Pop")),
            SmartPlaylistRule(RuleField.YEAR, RuleOp.GT, listOf("2020"))
        )
    )
    val state = SmartEditorState(
        name = "Recent K-Pop",
        ruleSet = sampleRules
    )
    val preview = listOf(
        Song(1L, "Moonlight Sunrise", "TWICE", "Ready to Be", 180_000L, sourceUri = "", source = SongSource.LOCAL),
        Song(2L, "Ditto", "NewJeans", "OMG", 186_000L, sourceUri = "", source = SongSource.LOCAL)
    )

    InamiTheme {
        SmartPlaylistEditorContent(
            smartPlaylistId = 1L,
            state = state,
            preview = preview,
            onNavigateUp = {},
            onDelete = {},
            onSetName = {},
            onSetCombine = {},
            onUpdateField = { _, _ -> },
            onUpdateOp = { _, _ -> },
            onUpdateValue = { _, _, _ -> },
            onRemoveRule = {},
            onAddRule = {},
            onSave = {}
        )
    }
}
