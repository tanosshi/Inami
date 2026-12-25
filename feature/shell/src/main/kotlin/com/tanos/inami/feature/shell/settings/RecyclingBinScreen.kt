package com.tanos.inami.feature.shell.settings

import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.component.InamiTooltip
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R

@Composable
fun RecyclingBinScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecyclingBinViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.grantFolderAccess(uri.toString())
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = stringResource(R.string.shell_recycling_bin),
                onNavigateUp = onNavigateUp,
                actions = {
                    InamiTooltip(stringResource(R.string.settings_grant_folder_access)) {
                        IconButton(onClick = { haptic.quickClick(); folderPicker.launch(null) }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.CreateNewFolder, contentDescription = stringResource(R.string.settings_grant_folder_access))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            if (songs.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.settings_the_recycling_bin_is_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(onClick = { haptic.quickClick(); viewModel.restoreAll() }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.settings_restore_all))
                    }
                    OutlinedButton(onClick = { haptic.quickClick(); viewModel.emptyNow() }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.settings_empty_now))
                    }
                }
                Text(
                    stringResource(R.string.settings_android_asks_for_confirmation_before),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                val listState = rememberLazyListState()
                LazyColumn(
                    modifier = Modifier.fillMaxSize().scrollTopFade(listState),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(songs, key = { it.id }) { song ->
                        ListItem(
                            supportingContent = { Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    InamiTooltip(stringResource(R.string.settings_restore)) {
                                        IconButton(onClick = { haptic.quickClick(); viewModel.restore(song.id) }, shapes = IconButtonDefaults.shapes()) {
                                            Icon(Icons.Filled.Restore, contentDescription = stringResource(R.string.settings_restore))
                                        }
                                    }
                                    InamiTooltip(stringResource(R.string.settings_delete_forever)) {
                                        IconButton(onClick = { haptic.quickClick(); viewModel.purge(song.id) }, shapes = IconButtonDefaults.shapes()) {
                                            Icon(Icons.Filled.DeleteForever, contentDescription = stringResource(R.string.settings_delete_forever))
                                        }
                                    }
                                }
                            },
                        ) {
                            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
