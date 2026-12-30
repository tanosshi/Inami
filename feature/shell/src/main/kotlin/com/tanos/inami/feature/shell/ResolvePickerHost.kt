package com.tanos.inami.feature.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.ResolveRetryPickerState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.InamiFactTag
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.feature.shell.settings.ResolveProgressViewModel
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamSource

/**
 * Diverse match picker for retrying a failed resolve item: shows YouTube Music and Soulseek
 * candidates side by side. Deliberately separate from SoulseekPickerHost, which stays untouched.
 */
@Composable
fun ResolvePickerHost(viewModel: ResolveProgressViewModel = hiltViewModel()) {
    val picker by viewModel.retryPicker.collectAsStateWithLifecycle()
    val state = picker ?: return
    InamiSheet(
        title = "Which one is it?",
        subtitle = state.item.displayTitle,
        onDismiss = viewModel::dismissPicker,
        scrollable = false,
        modifier = Modifier.imePadding(),
    ) {
        ResolvePickerContent(
            state = state,
            onSearch = viewModel::searchPicker,
            onPick = { candidate -> viewModel.pick(state.item.id, candidate) },
        )
    }
}

private enum class PickerStage { SEARCHING, FAILED, EMPTY, RESULTS }

@Composable
private fun ColumnScope.ResolvePickerContent(
    state: ResolveRetryPickerState,
    onSearch: (String) -> Unit,
    onPick: (RemoteTrack) -> Unit,
) {
    val haptic = LocalHapticController.current
    var words by rememberSaveable(state.item.id) { mutableStateOf(state.query) }
    AnimatedContent(
        targetState = when {
            state.isSearching -> PickerStage.SEARCHING
            state.searchFailed -> PickerStage.FAILED
            state.candidates.isEmpty() -> PickerStage.EMPTY
            else -> PickerStage.RESULTS
        },
        modifier = Modifier.weight(1f, fill = false),
        transitionSpec = InamiMotion.current.crossfade(),
        label = "resolvePicker",
    ) { stage ->
        when (stage) {
            PickerStage.SEARCHING -> Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.size(48.dp))
            }
            PickerStage.FAILED -> InamiErrorState(
                message = "Couldn't search",
                actionLabel = "Try again",
                onAction = { onSearch(state.query) },
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PickerStage.EMPTY -> InamiEmptyState(
                message = "No matches",
                hint = "Try other words below, or check your sources in Settings › Accounts & sources.",
                icon = Icons.Outlined.SearchOff,
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PickerStage.RESULTS -> CandidateList(state.candidates, onPick)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "None fit? Search with other words",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InamiSearchField(
            query = words,
            onQueryChange = { words = it },
            placeholder = "Song and artist",
            onSearch = {
                haptic.quickClick()
                onSearch(it)
            },
        )
    }
}

@Composable
private fun CandidateList(candidates: List<RemoteTrack>, onPick: (RemoteTrack) -> Unit) {
    val (files, streams) = remember(candidates) { candidates.partition { it.backend == StreamSource.SOULSEEK } }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
    ) {
        candidateSection("YouTube Music", "yt", streams, onPick)
        candidateSection("Soulseek · downloads the file", "sl", files, onPick)
    }
}

private fun LazyListScope.candidateSection(
    title: String,
    keyPrefix: String,
    candidates: List<RemoteTrack>,
    onPick: (RemoteTrack) -> Unit,
) {
    if (candidates.isEmpty()) return
    item(key = "$keyPrefix-header", contentType = "header") { SegmentedListHeader(title) }
    itemsIndexed(candidates, key = { _, track -> "${keyPrefix}_${track.sourceId}" }, contentType = { _, _ -> keyPrefix }) { index, track ->
        val haptic = LocalHapticController.current
        SegmentedListItem(
            index = index,
            count = candidates.size,
            onClick = {
                haptic.quickClick()
                onPick(track)
            },
            onClickLabel = "Use this one",
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            val file = track.soulseekItem
            if (file != null) FileCandidate(file) else StreamCandidate(track)
        }
    }
}

@Composable
private fun RowScope.StreamCandidate(track: RemoteTrack) {
    ArtworkImage(model = track.thumbnailUrl, contentDescription = null, modifier = Modifier.size(48.dp))
    InamiRowText(title = track.title, detail = track.artist)
    if (track.durationMs > 0) InamiFactTag(clock(track.durationMs / 1_000))
}

@Composable
private fun RowScope.FileCandidate(file: SoulseekSearchItem) {
    val quality = remember(file) { file.quality() }
    InamiRowIcon(if (quality.lossless) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote)
    InamiRowText(title = quality.label, detail = remember(file) { file.facts() })
    InamiFactTag(
        when {
            file.freeUploadSlot -> "Ready now"
            file.queueLength > 0 -> "${file.queueLength} in line"
            else -> "Busy"
        },
        highlighted = file.freeUploadSlot,
    )
}

internal data class FileQuality(val label: String, val lossless: Boolean)

private val LosslessTypes = setOf("flac", "alac", "wav", "aiff", "aif", "ape", "wv")

internal fun SoulseekSearchItem.quality(): FileQuality {
    val type = fileName.substringAfterLast('.', "").lowercase()
    val lossless = type in LosslessTypes
    val rate = bitrateKbps?.takeIf { it > 0 }
    val name = type.uppercase().ifEmpty { "Unknown type" }
    return FileQuality(
        label = when {
            lossless -> "Lossless $name"
            rate != null -> "$name, $rate kbps"
            else -> name
        },
        lossless = lossless,
    )
}

/** The file's own name comes first: it is the only sign of which version of a song it is. */
internal fun SoulseekSearchItem.facts(): String = buildList {
    add(fileName.substringAfterLast('\\').substringAfterLast('/').substringBeforeLast('.'))
    durationSeconds?.takeIf { it > 0 }?.let { add(clock(it.toLong())) }
    (sizeBytes / (1024 * 1024)).takeIf { it > 0 }?.let { add("$it MB") }
    add("from $username")
}.joinToString(" · ")

private fun clock(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)
