package com.tanos.inami.feature.library.picker

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.ScanState
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.ScanUiState
import com.tanos.inami.model.ScanSource

@Composable
fun FolderPickerScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scanState by viewModel.scanUiState.collectAsStateWithLifecycle()
    val userMessage by viewModel.userMessage.collectAsStateWithLifecycle()
    val autoRescanOnGrant by viewModel.autoRescanOnPermissionGrant.collectAsStateWithLifecycle()

    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    val treePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            // Persist the grant so the SAF scanner + tag writer keep access across reboots.
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            viewModel.addSafTree(uri.toString())
        }
    }
    val ignoredTreePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        uri?.let { viewModel.addIgnoredSafTree(it.toString()) }
    }

    FolderPickerScreen(
        scanState = scanState,
        userMessage = userMessage,
        onNavigateUp = onNavigateUp,
        onPickFolder = { treePicker.launch(null) },
        onIgnoreFolder = { ignoredTreePicker.launch(null) },
        onRemoveTree = viewModel::removeSafTree,
        onRestoreTree = viewModel::removeIgnoredSafTree,
        onRescan = { viewModel.rescan(null) },
        onRescanMediaStore = { viewModel.rescan(ScanSource.MEDIA_STORE) },
        onSchedulePeriodic = viewModel::schedulePeriodicScan,
        autoRescanOnGrant = autoRescanOnGrant,
        onAutoRescanOnGrantChange = viewModel::setAutoRescanOnPermissionGrant,
        onConsumeMessage = viewModel::consumeUserMessage,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderPickerScreen(
    scanState: ScanUiState,
    userMessage: String?,
    onNavigateUp: () -> Unit,
    onPickFolder: () -> Unit,
    onIgnoreFolder: () -> Unit,
    onRemoveTree: (String) -> Unit,
    onRestoreTree: (String) -> Unit,
    onRescan: () -> Unit,
    onRescanMediaStore: () -> Unit,
    onSchedulePeriodic: () -> Unit,
    autoRescanOnGrant: Boolean,
    onAutoRescanOnGrantChange: (Boolean) -> Unit,
    onConsumeMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(userMessage) {
        userMessage?.let {
            snackbarHostState.showSnackbar(it)
            onConsumeMessage()
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = "Library sources", onNavigateUp = onNavigateUp) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        FolderPickerContent(
            state = scanState,
            modifier = Modifier.padding(innerPadding).fillMaxSize(),
            onPickFolder = onPickFolder,
            onIgnoreFolder = onIgnoreFolder,
            onRemoveTree = onRemoveTree,
            onRestoreTree = onRestoreTree,
            onRescan = onRescan,
            onRescanMediaStore = onRescanMediaStore,
            onSchedulePeriodic = onSchedulePeriodic,
            autoRescanOnGrant = autoRescanOnGrant,
            onAutoRescanOnGrantChange = onAutoRescanOnGrantChange,
        )
    }
}

@Composable
private fun FolderPickerContent(
    state: ScanUiState,
    onPickFolder: () -> Unit,
    onIgnoreFolder: () -> Unit,
    onRemoveTree: (String) -> Unit,
    onRestoreTree: (String) -> Unit,
    onRescan: () -> Unit,
    onRescanMediaStore: () -> Unit,
    onSchedulePeriodic: () -> Unit,
    autoRescanOnGrant: Boolean,
    onAutoRescanOnGrantChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScanStatusRow(state.scan)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRescan, enabled = state.scan !is ScanState.Scanning, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Rescan all")
                }
                OutlinedButton(onClick = onRescanMediaStore, enabled = state.scan !is ScanState.Scanning, shapes = ButtonDefaults.shapes()) {
                    Text("MediaStore only")
                }
            }
        }

        item {
            OutlinedButton(onClick = onSchedulePeriodic, shapes = ButtonDefaults.shapes()) {
                Text("Schedule periodic background scan (12h)")
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-rescan on permission grant", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Scan the device library automatically when music access is granted in system settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = autoRescanOnGrant, onCheckedChange = onAutoRescanOnGrantChange)
            }
        }

        item {
            HorizontalDivider()
        }

        item {
            Text("Folders (SAF)", style = MaterialTheme.typography.titleMedium)
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPickFolder,
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add folder")
                }
                OutlinedButton(
                    onClick = onIgnoreFolder,
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.FolderOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Ignore folder")
                }
            }
        }

        if (state.safTrees.isEmpty()) {
            item {
                Text(
                    "No folders added. MediaStore is scanned by default; add a folder for write access " +
                        "(needed by the tag editor) or to index music MediaStore misses.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(state.safTrees, key = { "source:$it" }) { treeUri ->
                ListItem(
                    headlineContent = {
                        Text(
                            text = prettyTreeUri(treeUri),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.Folder, contentDescription = null) },
                    trailingContent = {
                        IconButton(onClick = { onRemoveTree(treeUri) }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove folder")
                        }
                    },
                )
            }
        }

        item {
            HorizontalDivider()
        }

        item {
            Text("Ignored folders", style = MaterialTheme.typography.titleMedium)
        }

        if (state.ignoredSafTrees.isEmpty()) {
            item {
                Text(
                    "Songs in ignored folders and their subfolders are left out of library scans.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(state.ignoredSafTrees, key = { "ignored:$it" }) { treeUri ->
                ListItem(
                    headlineContent = {
                        Text(
                            text = prettyTreeUri(treeUri),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    supportingContent = { Text("Songs excluded from scans") },
                    leadingContent = { Icon(Icons.Filled.FolderOff, contentDescription = null) },
                    trailingContent = {
                        IconButton(onClick = { onRestoreTree(treeUri) }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Restore, contentDescription = "Include folder again")
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ScanStatusRow(scan: ScanState) {
    when (scan) {
        ScanState.Idle ->
            Text("Idle", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        is ScanState.Scanning -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (scan.total > 0) {
                        "Scanning ${scan.scanned} / ${scan.total}"
                    } else {
                        "Discovering files… this can take a moment for large folders"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (scan.total > 0) {
                    LinearProgressIndicator(
                        progress = { scan.scanned.toFloat() / scan.total.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        is ScanState.Done ->
            Text(
                "Done: +${scan.added} added, ${scan.updated} updated, ${scan.removed} removed",
                style = MaterialTheme.typography.bodyMedium,
            )

        is ScanState.Error ->
            Text(
                "Scan error: ${scan.message}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
    }
}

/** Render a SAF tree URI as the trailing path-ish segment for readability. */
private fun prettyTreeUri(treeUri: String): String {
    val decoded = Uri.decode(treeUri)
    return decoded.substringAfterLast(':').ifBlank { decoded }
}

@Preview(showBackground = true)
@Composable
private fun FolderPickerScreenPreview() {
    InamiTheme {
        FolderPickerScreen(
            scanState = ScanUiState(
                scan = ScanState.Scanning(scanned = 42, total = 100),
                safTrees = listOf("content://com.android.externalstorage.documents/tree/primary%3AMusic"),
                ignoredSafTrees = listOf(
                    "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FPodcasts",
                ),
            ),
            userMessage = null,
            onNavigateUp = {},
            onPickFolder = {},
            onIgnoreFolder = {},
            onRemoveTree = {},
            onRestoreTree = {},
            onRescan = {},
            onRescanMediaStore = {},
            onSchedulePeriodic = {},
            autoRescanOnGrant = true,
            onAutoRescanOnGrantChange = {},
            onConsumeMessage = {},
        )
    }
}
