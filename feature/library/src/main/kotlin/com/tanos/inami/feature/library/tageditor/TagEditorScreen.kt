package com.tanos.inami.feature.library.tageditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.LocalHapticController

@Composable
fun TagEditorScreen(
    songId: Long,
    onNavigateUp: () -> Unit,
    onWritten: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TagEditorViewModel = hiltViewModel(),
) {
    LaunchedEffect(songId) { viewModel.load(songId) }
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.phase) {
        if (state.phase == TagEditorPhase.Written) onWritten()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = if (state.phase == TagEditorPhase.Confirming) "Confirm changes" else "Edit tags",
                onNavigateUp = onNavigateUp,
            )
        },
    ) { innerPadding ->
        val content = Modifier.padding(innerPadding).fillMaxSize()
        when (state.phase) {
            TagEditorPhase.Loading,
            TagEditorPhase.Previewing,
            TagEditorPhase.Writing,
            -> Column(content, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                LoadingIndicator()
            }

            TagEditorPhase.Editing -> EditForm(
                tags = state.editable,
                onTitleChange = viewModel::onTitleChange,
                onArtistChange = viewModel::onArtistChange,
                onAlbumChange = viewModel::onAlbumChange,
                onGenreChange = viewModel::onGenreChange,
                onYearChange = viewModel::onYearChange,
                onTrackChange = viewModel::onTrackNumberChange,
                onPreview = viewModel::preview,
                modifier = content,
            )

            TagEditorPhase.Confirming, TagEditorPhase.Written -> DiffPreview(
                diff = state.diff,
                onConfirm = viewModel::confirmWrite,
                onBack = viewModel::backToEditing,
                modifier = content,
            )

            TagEditorPhase.Error -> Column(
                content.padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = state.errorMessage ?: "Something went wrong",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
private fun EditForm(
    tags: EditableTags,
    onTitleChange: (String) -> Unit,
    onArtistChange: (String) -> Unit,
    onAlbumChange: (String) -> Unit,
    onGenreChange: (String) -> Unit,
    onYearChange: (String) -> Unit,
    onTrackChange: (String) -> Unit,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TagField("Title", tags.title, onTitleChange)
        TagField("Artist", tags.artist, onArtistChange)
        TagField("Album", tags.album, onAlbumChange)
        TagField("Genre", tags.genre, onGenreChange)
        TagField("Year", tags.year, onYearChange, numeric = true)
        TagField("Track #", tags.trackNumber, onTrackChange, numeric = true)
        Button(
            onClick = { haptic.quickClick(); onPreview() },
            modifier = Modifier.fillMaxWidth(),
            enabled = tags.title.isNotBlank(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text("Preview changes")
        }
    }
}

@Composable
private fun TagField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
        keyboardOptions = if (numeric) {
            androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number)
        } else {
            androidx.compose.foundation.text.KeyboardOptions.Default
        },
    )
}

@Composable
private fun DiffPreview(
    diff: List<MetadataDiff>,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Column(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(diff, key = { it.field }) { row -> DiffRow(row) }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = { haptic.quickClick(); onBack() }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Back") }
            Button(
                onClick = { haptic.successPulse(); onConfirm() },
                modifier = Modifier.weight(1f),
                enabled = diff.any { it.changed },
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                Text("Confirm & write")
            }
        }
    }
}

@Composable
private fun DiffRow(row: MetadataDiff) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = if (row.changed) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = row.field,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (row.changed) FontWeight.Bold else FontWeight.Normal,
            )
            if (row.input.isNotBlank()) {
                Text(
                    text = row.input,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = if (row.changed) TextDecoration.LineThrough else TextDecoration.None,
                )
            }
            Text(
                text = row.output.ifBlank { "—" },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
