package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.storage.formatBytes
import com.tanos.inami.feature.shell.storage.songCount
import com.tanos.inami.model.Song

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecyclingBinScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecyclingBinViewModel = hiltViewModel(),
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.grantFolderAccess(uri.toString())
    }
    var confirmEmpty by rememberSaveable { mutableStateOf(false) }
    var confirmPurge by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = stringResource(R.string.shell_recycling_bin),
                onNavigateUp = onNavigateUp,
                actions = { BinMenu(onGrantFolder = { folderPicker.launch(null) }) },
            )
        },
    ) { innerPadding ->
        val deleted = songs
        when {
            deleted == null -> Box(Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            deleted.isEmpty() -> InamiEmptyState(
                message = stringResource(R.string.settings_the_recycling_bin_is_empty),
                hint = stringResource(R.string.settings_bin_empty_hint),
                icon = Icons.Rounded.DeleteOutline,
                modifier = Modifier.padding(innerPadding).fillMaxSize(),
            )
            else -> {
                val listState = rememberLazyListState()
                LazyColumn(
                    modifier = Modifier.padding(innerPadding).fillMaxSize().scrollTopFade(listState),
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
                ) {
                    item(key = "summary") {
                        BinSummary(deleted, onRestoreAll = viewModel::restoreAll, onEmpty = { confirmEmpty = true })
                    }
                    itemsIndexed(deleted, key = { _, song -> song.id }) { index, song ->
                        DeletedSongRow(
                            song = song,
                            index = index,
                            count = deleted.size,
                            onRestore = { viewModel.restore(song.id) },
                            onDelete = { confirmPurge = song.id },
                            modifier = Modifier.animateItem(
                                fadeInSpec = InamiMotion.current.effects(),
                                placementSpec = InamiMotion.current.spatial(),
                                fadeOutSpec = InamiMotion.current.fastEffects(),
                            ),
                        )
                    }
                }
            }
        }
    }

    val deleted = songs.orEmpty()
    if (confirmEmpty && deleted.isNotEmpty()) {
        EmptyBinDialog(
            songs = deleted.size,
            bytes = remember(deleted) { deleted.sumOf(Song::sizeBytes) },
            onConfirm = {
                confirmEmpty = false
                viewModel.emptyNow()
            },
            onDismiss = { confirmEmpty = false },
        )
    }
    deleted.firstOrNull { it.id == confirmPurge }?.let { song ->
        InamiConfirmDialog(
            title = stringResource(R.string.settings_delete_song_for_good, song.title),
            text = stringResource(R.string.settings_delete_song_for_good_text),
            confirmLabel = stringResource(R.string.storage_delete_for_good),
            onConfirm = {
                confirmPurge = null
                viewModel.purge(song.id)
            },
            onDismiss = { confirmPurge = null },
            icon = Icons.Rounded.DeleteForever,
            destructive = true,
            dismissLabel = stringResource(R.string.shell_cancel),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BinMenu(onGrantFolder: () -> Unit) {
    val haptic = LocalHapticController.current
    var open by remember { mutableStateOf(false) }
    Box {
        InamiTooltip(stringResource(R.string.settings_more_options)) {
            IconButton(
                onClick = {
                    haptic.quickClick()
                    open = true
                },
                shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.settings_more_options)) }
        }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_grant_folder_access),
                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                onClick = {
                    open = false
                    onGrantFolder()
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BinSummary(songs: List<Song>, onRestoreAll: () -> Unit, onEmpty: () -> Unit) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val size = remember(songs, context) { formatBytes(context, songs.sumOf(Song::sizeBytes)) }
    Surface(
        shape = cardShapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(bottom = 13.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${songCount(songs.size)} · $size", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(stringResource(R.string.settings_bin_summary), style = MaterialTheme.typography.bodyMedium)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 12.dp),
            ) {
                Button(
                    onClick = {
                        haptic.successPulse()
                        onRestoreAll()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_restore_all)) }
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onEmpty()
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.settings_empty_bin)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeletedSongRow(
    song: Song,
    index: Int,
    count: Int,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier,
        onClick = {
            haptic.quickClick()
            onDelete()
        },
        onClickLabel = stringResource(R.string.settings_delete_forever),
    ) {
        ArtworkImage(song.artworkUri, contentDescription = null, modifier = Modifier.size(48.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip(stringResource(R.string.settings_restore)) {
            FilledTonalIconButton(
                onClick = {
                    haptic.quickClick()
                    onRestore()
                },
                shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.Rounded.Restore, contentDescription = stringResource(R.string.settings_restore)) }
        }
    }
}
