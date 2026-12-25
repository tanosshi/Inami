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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.ScanState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.hasPermission
import com.tanos.inami.feature.shell.rememberAudioAccess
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
    val audio = rememberAudioAccess(
        onAllowed = {
            haptic.successPulse()
            onAudioPermissionGranted()
        },
    )
    val notificationsNeeded = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var notificationsGranted by remember {
        mutableStateOf(!notificationsNeeded || context.hasPermission(Manifest.permission.POST_NOTIFICATIONS))
    }
    val songCount by viewModel.songCount.collectAsStateWithLifecycle()
    val scan by viewModel.scanState.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        if (notificationsNeeded) notificationsGranted = context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        onPauseOrDispose { }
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
        title = stringResource(R.string.setup_wheres_your_music),
        subtitle = stringResource(R.string.setup_inami_plays_whats_on_this_phone_allow),
        modifier = modifier,
    ) {
        SetupSegmentedColumn {
            LibraryStatusCard(songCount = songCount, scan = scan, onRescan = viewModel::rescanLibrary)
            SetupChoiceCard(
                corners = OuterCorners.stacked(1, 3),
                selected = audio.allowed,
                icon = Icons.Rounded.LibraryMusic,
                title = if (audio.allowed) stringResource(R.string.setup_music_access_allowed) else stringResource(R.string.setup_allow_music_access),
                description = if (audio.allowed) stringResource(R.string.setup_inami_finds_new_songs_on_its_own) else stringResource(R.string.setup_finds_every_song_stored_on_this_phone),
                onClick = audio.ask,
                enabled = !audio.allowed,
                extra = if (audio.declined && !audio.allowed) {
                    {
                        Text(
                            stringResource(R.string.setup_access_was_declined_tap_again_to_open),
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
                title = if (folders.isEmpty()) stringResource(R.string.setup_choose_folders) else stringResource(R.string.setup_add_another_folder),
                description = stringResource(R.string.setup_only_the_folders_you_pick_works_without),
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
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.shell_remove, folder.name), modifier = Modifier.size(18.dp))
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
                SetupGroupTitle(stringResource(R.string.shell_notifications))
                SetupSegmentedColumn {
                    SetupSwitchItem(
                        index = 0,
                        count = 1,
                        icon = Icons.Rounded.NotificationsActive,
                        title = stringResource(R.string.setup_playback_controls),
                        description = stringResource(R.string.setup_lock_screen_controls_and_download),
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
                                0 -> stringResource(R.string.shell_no_songs_yet)
                                1 -> stringResource(R.string.setup_1_song_found)
                                else -> stringResource(R.string.setup_songs_found, formatter.format(count))
                            },
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                    }
                    Text(
                        text = when (scan) {
                            is ScanState.Scanning -> if (scan.total > 0) {
                                stringResource(R.string.setup_scanning_of, formatter.format(scan.scanned), formatter.format(scan.total))
                            } else {
                                stringResource(R.string.setup_scanning_your_music)
                            }
                            is ScanState.Error -> stringResource(R.string.setup_the_last_scan_failed_try_again)
                            else -> if (songCount > 0) stringResource(R.string.setup_your_library_is_ready) else stringResource(R.string.setup_allow_access_or_pick_a_folder_to)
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
                        Text(stringResource(R.string.setup_scan), modifier = Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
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
