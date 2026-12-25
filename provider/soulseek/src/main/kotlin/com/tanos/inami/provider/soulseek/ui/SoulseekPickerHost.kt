package com.tanos.inami.provider.soulseek.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.SoulseekPickerState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.model.SoulseekSearchItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoulseekPickerHost(viewModel: SoulseekPickerViewModel = hiltViewModel()) {
    val haptic = LocalHapticController.current
    val picker by viewModel.picker.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val canUseYouTube by viewModel.canUseYouTube.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(status) {
        status?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeStatus()
        }
    }
    Box(Modifier.fillMaxSize()) {
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
    }

    val state = picker ?: return
    ModalBottomSheet(
        onDismissRequest = viewModel::dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        PickerContent(
            state = state,
            canUseYouTube = canUseYouTube,
            onSearch = {
                haptic.quickClick()
                viewModel.research(it)
            },
            onPick = {
                haptic.quickClick()
                viewModel.pick(it)
            },
            onUseYouTube = {
                haptic.quickClick()
                viewModel.useYtDlp()
            },
            onDismiss = {
                haptic.quickClick()
                viewModel.dismiss()
            },
        )
    }
}

private enum class PickerPhase { SEARCHING, FAILED, EMPTY, RESULTS }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickerContent(
    state: SoulseekPickerState,
    canUseYouTube: Boolean,
    onSearch: (String) -> Unit,
    onPick: (SoulseekSearchItem) -> Unit,
    onUseYouTube: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable(state.track.sourceId) { mutableStateOf(state.query) }
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Which file is it?",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                "No sure match for \"${state.track.title}\". Pick one or search with other words.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        InamiSearchField(query = query, onQueryChange = { query = it }, placeholder = "Search Soulseek", onSearch = onSearch)
        AnimatedContent(
            targetState = when {
                state.isSearching -> PickerPhase.SEARCHING
                state.error != null -> PickerPhase.FAILED
                state.items.isEmpty() -> PickerPhase.EMPTY
                else -> PickerPhase.RESULTS
            },
            transitionSpec = InamiMotion.current.crossfade(),
            label = "pickerPhase",
        ) { phase ->
            when (phase) {
                PickerPhase.SEARCHING -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.size(48.dp))
                }
                PickerPhase.FAILED -> InamiEmptyState(
                    message = "Search didn't work",
                    icon = Icons.Rounded.CloudOff,
                    hint = state.error,
                    actionLabel = "Try again",
                    onAction = { onSearch(query) },
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PickerPhase.EMPTY -> InamiEmptyState(
                    message = "Nobody has it right now",
                    icon = Icons.Rounded.SearchOff,
                    hint = "Fewer words often find more. Try only the artist or the title.",
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PickerPhase.RESULTS -> LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
                ) {
                    itemsIndexed(
                        state.items,
                        key = { index, item -> "$index ${item.username} ${item.fileName}" },
                        contentType = { _, _ -> "file" },
                    ) { index, item -> ResultRow(item, index, state.items.size, onClick = { onPick(item) }) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            if (canUseYouTube) {
                FilledTonalButton(onClick = onUseYouTube, shapes = ButtonDefaults.shapes()) { Text("Download from YouTube") }
            }
        }
    }
}

@Composable
private fun ResultRow(item: SoulseekSearchItem, index: Int, count: Int, onClick: () -> Unit) {
    val name = item.fileName.substringAfterLast('\\').substringAfterLast('/')
    SegmentedListItem(
        index = index,
        count = count,
        onClick = onClick,
        onClickLabel = "Download",
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                name.substringBeforeLast('.'),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    item.bitrateKbps?.let { "$it kbps" },
                    "${item.sizeBytes / BYTES_PER_MB} MB".takeIf { item.sizeBytes >= BYTES_PER_MB },
                    item.username,
                    if (item.freeUploadSlot) "starts right away" else "has a queue",
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            name.substringAfterLast('.', "").uppercase(),
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

private const val BYTES_PER_MB = 1024L * 1024L
