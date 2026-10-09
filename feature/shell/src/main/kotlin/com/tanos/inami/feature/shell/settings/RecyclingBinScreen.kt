package com.tanos.inami.feature.shell.settings

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.scrollTopFade

@Composable
fun RecyclingBinScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecyclingBinViewModel = hiltViewModel(),
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val pendingConsent by viewModel.pendingConsent.collectAsStateWithLifecycle()
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.grantFolderAccess(uri.toString())
    }
    val deleteConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onConsentResult(result.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(pendingConsent) {
        pendingConsent?.let {
            deleteConsentLauncher.launch(IntentSenderRequest.Builder(it.intentSender).build())
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = "Recycling bin",
                onNavigateUp = onNavigateUp,
                actions = {
                    IconButton(onClick = { folderPicker.launch(null) }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = "Grant folder access")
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
                        "The recycling bin is empty.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(onClick = viewModel::restoreAll, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                        Text("Restore all")
                    }
                    OutlinedButton(onClick = viewModel::emptyNow, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                        Text("Empty now")
                    }
                }
                Text(
                    "Android asks for confirmation before files on this device are deleted.",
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
                            headlineContent = { Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(onClick = { viewModel.restore(song.id) }, shapes = IconButtonDefaults.shapes()) {
                                        Icon(Icons.Filled.Restore, contentDescription = "Restore")
                                    }
                                    IconButton(onClick = { viewModel.purge(song.id) }, shapes = IconButtonDefaults.shapes()) {
                                        Icon(Icons.Filled.DeleteForever, contentDescription = "Delete forever")
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
