package com.tanos.inami.feature.shell.setup

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.ScanState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.hasPermission
import com.tanos.inami.feature.shell.requiredAudioPermission
import java.text.NumberFormat

@Composable
internal fun SetupLibraryPage(
    viewModel: SetupViewModel,
    onAudioPermissionGranted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val audioPermission = remember { requiredAudioPermission() }
    var audioGranted by remember { mutableStateOf(context.hasPermission(audioPermission)) }
    var audioDenied by rememberSaveable { mutableStateOf(false) }
    val notificationsNeeded = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var notificationsGranted by remember {
        mutableStateOf(!notificationsNeeded || context.hasPermission(Manifest.permission.POST_NOTIFICATIONS))
    }
    val songCount by viewModel.songCount.collectAsStateWithLifecycle()
    val scan by viewModel.scanState.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        val granted = context.hasPermission(audioPermission)
        if (granted && !audioGranted) onAudioPermissionGranted()
        audioGranted = granted
        if (granted) audioDenied = false
        if (notificationsNeeded) notificationsGranted = context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        onPauseOrDispose { }
    }

    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        audioGranted = granted
        audioDenied = !granted
        if (granted) {
            haptic.successPulse()
            onAudioPermissionGranted()
        }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsGranted = granted
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            haptic.successPulse()
            viewModel.addMusicFolder(uri)
        }
    }

    SetupPageLayout(
        page = SetupPage.LIBRARY,
        title = "Where's your music?",
        subtitle = "Inami plays what's on this phone. Allow access to all of it, or pick only the folders you want.",
        modifier = modifier,
    ) {
        SetupSegmentedColumn {
            LibraryStatusCard(songCount = songCount, scan = scan, onRescan = viewModel::rescanLibrary)
            SetupChoiceCard(
                corners = OuterCorners.stacked(1, 3),
                selected = audioGranted,
                icon = Icons.Rounded.LibraryMusic,
                title = if (audioGranted) "Music access allowed" else "Allow music access",
                description = if (audioGranted) "Inami finds new songs on its own." else "Finds every song stored on this phone.",
                onClick = {
                    when {
                        audioGranted -> Unit
                        audioDenied -> context.startActivity(appSettingsIntent(context.packageName))
                        else -> audioLauncher.launch(audioPermission)
                    }
                },
                enabled = !audioGranted,
                extra = if (audioDenied && !audioGranted) {
                    {
                        Text(
                            "Access was declined. Tap again to open Android's app settings, or choose folders below.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                } else {
                    null
                },
            )
            SetupChoiceCard(
                corners = OuterCorners.stacked(2, 3),
                selected = folders.isNotEmpty(),
                icon = Icons.Rounded.CreateNewFolder,
                title = if (folders.isEmpty()) "Choose folders" else "Add another folder",
                description = "Only the folders you pick. Works without music access.",
                onClick = { folderLauncher.launch(null) },
                extra = if (folders.isEmpty()) {
                    null
                } else {
                    {
                        folders.forEach { folder ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(folder.name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        haptic.quickClick()
                                        viewModel.removeMusicFolder(folder.treeUri)
                                    },
                                    shapes = IconButtonDefaults.shapes(),
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove ${folder.name}", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                },
            )
        }
        AnimatedVisibility(
            visible = notificationsNeeded,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            Column {
                SetupGroupTitle("Notifications")
                SetupSegmentedColumn {
                    SetupSwitchItem(
                        index = 0,
                        count = 1,
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Playback controls",
                        description = "Lock screen controls and download progress.",
                        checked = notificationsGranted,
                        onCheckedChange = { wanted ->
                            if (wanted && !notificationsGranted) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else if (!wanted && notificationsGranted) {
                                context.startActivity(appSettingsIntent(context.packageName))
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryStatusCard(songCount: Int, scan: ScanState, onRescan: () -> Unit) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val formatter = remember { NumberFormat.getIntegerInstance() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = groupShape(OuterCorners.stacked(0, 3)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AnimatedContent(
                    targetState = scan is ScanState.Scanning,
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    label = "setupScanIcon",
                ) { scanning ->
                    if (scanning) {
                        LoadingIndicator(modifier = Modifier.size(36.dp))
                    } else {
                        Icon(
                            if (songCount > 0) Icons.Rounded.CheckCircle else Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = songCount,
                        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                        label = "setupSongCount",
                    ) { count ->
                        Text(
                            text = when (count) {
                                0 -> "No songs yet"
                                1 -> "1 song found"
                                else -> "${formatter.format(count)} songs found"
                            },
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                    }
                    Text(
                        text = when (scan) {
                            is ScanState.Scanning -> if (scan.total > 0) {
                                "Scanning ${formatter.format(scan.scanned)} of ${formatter.format(scan.total)}"
                            } else {
                                "Scanning your music"
                            }
                            is ScanState.Error -> "The last scan failed. Try again."
                            else -> if (songCount > 0) "Your library is ready." else "Allow access or pick a folder to start."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (scan !is ScanState.Scanning) {
                    OutlinedButton(
                        onClick = {
                            haptic.quickClick()
                            onRescan()
                        },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Scan", modifier = Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            if (scan is ScanState.Scanning) {
                val fraction = if (scan.total > 0) (scan.scanned.toFloat() / scan.total).coerceIn(0f, 1f) else null
                if (fraction != null) {
                    LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private fun appSettingsIntent(packageName: String): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
