package com.tanos.inami.feature.library.smart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Card
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = if (smartPlaylistId == null) "New smart playlist" else "Edit smart playlist",
                onNavigateUp = onNavigateUp,
                actions = {
                    if (smartPlaylistId != null) {
                        IconButton(onClick = { viewModel.delete(onSaved) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::setName,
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
                    selected = state.ruleSet.combine == RuleCombine.ALL,
                    onClick = { viewModel.setCombine(RuleCombine.ALL) },
                    label = { Text("All") },
                )
                FilterChip(
                    selected = state.ruleSet.combine == RuleCombine.ANY,
                    onClick = { viewModel.setCombine(RuleCombine.ANY) },
                    label = { Text("Any") },
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(state.ruleSet.rules) { index, rule ->
                    RuleRow(
                        rule = rule,
                        onFieldChange = { viewModel.updateField(index, it) },
                        onOpChange = { viewModel.updateOp(index, it) },
                        onValueChange = { vi, v -> viewModel.updateValue(index, vi, v) },
                        onRemove = { viewModel.removeRule(index) },
                    )
                }
                item {
                    OutlinedButton(onClick = viewModel::addRule, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text("  Add rule")
                    }
                }
            }

            if (state.validationError != null) {
                Text(
                    text = state.validationError!!,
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
                Button(onClick = { viewModel.save(onSaved) }) {
                    Icon(Icons.Filled.Save, contentDescription = null)
                    Text("  Save")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RuleRow(
    rule: SmartPlaylistRule,
    onFieldChange: (RuleField) -> Unit,
    onOpChange: (RuleOp) -> Unit,
    onValueChange: (Int, String) -> Unit,
    onRemove: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EnumDropdown(
                    label = "Field",
                    options = RuleField.entries,
                    selected = rule.field,
                    optionLabel = { it.label() },
                    onSelect = onFieldChange,
                    modifier = Modifier.weight(1f),
                )
                EnumDropdown(
                    label = "Op",
                    options = RuleOp.entries,
                    selected = rule.op,
                    optionLabel = { it.label() },
                    onSelect = onOpChange,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRemove) {
                    Icon(Icons.Filled.Delete, contentDescription = "Remove rule")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rule.values.getOrElse(0) { "" },
                    onValueChange = { onValueChange(0, it) },
                    label = { Text(if (rule.op == RuleOp.BETWEEN) "From" else "Value") },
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
            modifier = Modifier.menuAnchor(MenuAnchorTypePrimaryNotEditable, true).width(160.dp),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

private val MenuAnchorTypePrimaryNotEditable =
    androidx.compose.material3.ExposedDropdownMenuAnchorType.PrimaryNotEditable

private fun RuleField.label(): String = when (this) {
    RuleField.GENRE -> "Genre"
    RuleField.PLAY_COUNT -> "Play count"
    RuleField.DATE_ADDED -> "Date added"
    RuleField.RATING -> "Rating"
    RuleField.ARTIST -> "Artist"
    RuleField.YEAR -> "Year"
    RuleField.LAST_PLAYED -> "Last played"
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
