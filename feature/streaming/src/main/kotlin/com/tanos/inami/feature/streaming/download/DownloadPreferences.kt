package com.tanos.inami.feature.streaming.download

import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.MAX_CONCURRENT_DOWNLOADS
import com.tanos.inami.model.MIN_CONCURRENT_DOWNLOADS

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadOptionsSheet(
    state: DownloadsUiState,
    onWifiOnlyChange: (Boolean) -> Unit,
    onMaxConcurrentChange: (Int) -> Unit,
    onFormatChange: (DownloadFormat) -> Unit,
    onChooseFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(
                "Download options",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(start = 8.dp, bottom = 16.dp).semantics { heading() },
            )
            DownloadPreferences(state, onWifiOnlyChange, onMaxConcurrentChange, onFormatChange, onChooseFolder)
        }
    }
}

@Composable
private fun DownloadPreferences(
    state: DownloadsUiState,
    onWifiOnlyChange: (Boolean) -> Unit,
    onMaxConcurrentChange: (Int) -> Unit,
    onFormatChange: (DownloadFormat) -> Unit,
    onChooseFolder: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val rowColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        SegmentedListItem(
            index = 0,
            count = ROWS,
            containerColor = rowColor,
            enabled = state.loaded,
            onClick = { haptic.toggleSwitch(); onWifiOnlyChange(!state.wifiOnly) },
        ) {
            RowIcon(Icons.Rounded.Wifi)
            RowText(
                title = "Download on Wi-Fi only",
                subtitle = when {
                    state.waitingForWifi -> "On mobile data now. Queued songs wait for Wi-Fi."
                    state.wifiOnly -> "Mobile data is never used for downloads"
                    else -> "Downloads also use mobile data"
                },
                subtitleColor = if (state.waitingForWifi) MaterialTheme.colorScheme.tertiary else muted,
                modifier = Modifier.weight(1f),
            )
            InamiSwitch(
                checked = state.wifiOnly,
                onCheckedChange = { haptic.toggleSwitch(); onWifiOnlyChange(it) },
                enabled = state.loaded,
            )
        }
        SegmentedListItem(index = 1, count = ROWS, containerColor = rowColor, enabled = state.loaded) {
            RowIcon(Icons.Rounded.Layers)
            RowText(
                title = "Concurrent downloads",
                subtitle = "New downloads split into this many lanes",
                subtitleColor = muted,
                modifier = Modifier.weight(1f),
            )
            ConcurrencyStepper(
                value = state.maxConcurrentDownloads,
                enabled = state.loaded,
                onChange = { haptic.microDialPrecision(); onMaxConcurrentChange(it) },
            )
        }
        SegmentedListItem(index = 2, count = ROWS, containerColor = rowColor, enabled = state.loaded) {
            RowIcon(Icons.Rounded.AudioFile)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RowText(
                    title = "Format",
                    subtitle = if (state.defaultFormat == DownloadFormat.FLAC) {
                        "Larger file. Lossless only when the source is."
                    } else {
                        "Smaller file, plays everywhere"
                    },
                    subtitleColor = muted,
                )
                InamiConnectedChoiceGroup(
                    options = DownloadFormat.entries,
                    selected = state.defaultFormat,
                    onSelect = onFormatChange,
                    label = { it.name },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        val folder = remember(state.downloadTreeUri) { state.downloadTreeUri?.let(::folderLabel) }
        SegmentedListItem(
            index = 3,
            count = ROWS,
            containerColor = rowColor,
            enabled = state.loaded,
            onClick = { haptic.quickClick(); onChooseFolder() },
            onClickLabel = "Choose download folder",
        ) {
            RowIcon(Icons.Rounded.Folder)
            RowText(
                title = "Download folder",
                subtitle = when {
                    folder == null -> "Not chosen yet. Downloads can't start without one."
                    state.folderProblem != null -> "$folder. ${state.folderProblem.reason}"
                    else -> folder
                },
                subtitleColor = if (folder == null || state.folderProblem != null) MaterialTheme.colorScheme.error else muted,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = muted)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConcurrencyStepper(value: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(
            onClick = { onChange(value - 1) },
            enabled = enabled && value > MIN_CONCURRENT_DOWNLOADS,
            shapes = IconButtonDefaults.shapes(),
        ) { Icon(Icons.Rounded.Remove, contentDescription = "Fewer at once") }
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleMediumEmphasized.tabularFigures(),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(min = 32.dp)
                .semantics { contentDescription = "$value at once" },
        )
        FilledTonalIconButton(
            onClick = { onChange(value + 1) },
            enabled = enabled && value < MAX_CONCURRENT_DOWNLOADS,
            shapes = IconButtonDefaults.shapes(),
        ) { Icon(Icons.Rounded.Add, contentDescription = "More at once") }
    }
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RowText(title: String, subtitle: String, subtitleColor: Color, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 2.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = subtitleColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** "primary:Music/Inami" reads as "Music/Inami"; a whole volume reads as its name. */
internal fun folderLabel(treeUri: String): String = runCatching {
    val documentId = DocumentsContract.getTreeDocumentId(Uri.parse(treeUri))
    val volume = documentId.substringBefore(':', "")
    val path = documentId.substringAfter(':', documentId).trim('/')
    when {
        path.isNotBlank() -> path
        volume == "primary" -> "Internal storage"
        else -> volume.ifBlank { documentId }
    }
}.getOrDefault(treeUri)

private const val ROWS = 4
