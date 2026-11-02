package com.tanos.inami.feature.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.ResolveRetryPickerState
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.shell.settings.ResolveProgressViewModel
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.designsystem.LocalHapticController

/**
 * Diverse match picker for retrying a failed resolve item: shows YouTube Music and Soulseek
 * candidates side by side. Deliberately separate from SoulseekPickerHost, which stays untouched.
 */
@Composable
fun ResolvePickerHost(viewModel: ResolveProgressViewModel = hiltViewModel()) {
    val picker by viewModel.retryPicker.collectAsStateWithLifecycle()
    val downloadsEnabled by viewModel.downloadsEnabled.collectAsStateWithLifecycle()
    val state = picker ?: return

    ModalBottomSheet(
        onDismissRequest = viewModel::dismissPicker,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        ResolvePickerContent(
            state = state,
            downloadsEnabled = downloadsEnabled,
            onPick = { candidate -> viewModel.pick(state.item.id, candidate) },
            onDismiss = viewModel::dismissPicker,
        )
    }
}

@Composable
private fun ResolvePickerContent(
    state: ResolveRetryPickerState,
    downloadsEnabled: Boolean,
    onPick: (RemoteTrack) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val youtubeCandidates = state.candidates.filter { it.backend != StreamSource.SOULSEEK }
    val soulseekCandidates = state.candidates.filter { it.backend == StreamSource.SOULSEEK }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        Text("Pick a match for", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            state.item.displayTitle,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (state.isSearching) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator()
            }
        } else if (state.candidates.isEmpty()) {
            Text(
                "No candidates found. Check the provider engines in Settings > Providers.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                if (youtubeCandidates.isNotEmpty()) {
                    item { SectionLabel("YouTube Music") }
                    items(youtubeCandidates, key = { "yt_${it.sourceId}" }) { candidate ->
                        ResolveCandidateRow(candidate, onClick = { onPick(candidate) })
                    }
                }
                if (soulseekCandidates.isNotEmpty()) {
                    item {
                        SectionLabel("Soulseek")
                        if (!downloadsEnabled) {
                            Text(
                                "Picking a Soulseek result will download it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                    }
                    items(soulseekCandidates, key = { "sl_${it.sourceId}" }) { candidate ->
                        ResolveCandidateRow(candidate, onClick = { onPick(candidate) })
                    }
                }
            }
        }
        TextButton(onClick = { haptic.quickClick(); onDismiss() }, modifier = Modifier.align(Alignment.End), shapes = ButtonDefaults.shapes()) { Text("Cancel") }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun ResolveCandidateRow(candidate: RemoteTrack, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    val soulseekItem = candidate.soulseekItem
    val subtitle = if (soulseekItem != null) {
        buildList {
            soulseekItem.bitrateKbps?.takeIf { it > 0 }?.let { add("${it}kbps") }
            (soulseekItem.sizeBytes / (1024 * 1024)).takeIf { it > 0 }?.let { add("${it}MB") }
            add(soulseekItem.username)
            if (soulseekItem.freeUploadSlot) add("free")
        }.joinToString(" · ")
    } else {
        listOfNotNull(
            candidate.artist?.takeIf { it.isNotBlank() },
            (candidate.durationMs / 1_000L).takeIf { it > 0 }?.let { seconds ->
                "%d:%02d".format(seconds / 60, seconds % 60)
            },
        ).joinToString(" · ")
    }
    ListItem(
        modifier = Modifier.clickable(onClick = { haptic.quickClick(); onClick() }),
        headlineContent = {
            Text(
                if (soulseekItem != null) {
                    soulseekItem.fileName.substringAfterLast('\\').substringAfterLast('/')
                } else {
                    candidate.title
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            if (subtitle.isNotBlank()) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        leadingContent = {
            ArtworkImage(
                model = candidate.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
            )
        },
    )
}
