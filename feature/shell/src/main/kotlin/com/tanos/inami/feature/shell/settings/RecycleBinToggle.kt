package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.tanos.inami.feature.shell.R
import kotlin.math.roundToInt
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController

@Composable
internal fun RecycleBinToggle(viewModel: LibraryDisplaySettingsViewModel = hiltViewModel()) {
    val display by viewModel.display.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    var confirmingOff by rememberSaveable { mutableStateOf(false) }
    val enabled = display?.recycleBinEnabled ?: true
    SwitchRow(
        title = stringResource(R.string.settings_use_the_recycling_bin),
        subtitle = if (enabled) {
            stringResource(R.string.settings_deleted_songs_wait_here_first_so_you)
        } else {
            stringResource(R.string.settings_deleted_songs_are_removed_from_this)
        },
        checked = enabled,
        enabled = display != null,
        optimistic = false,
        onCheckedChange = { wantOn ->
            if (wantOn) viewModel.update { it.copy(recycleBinEnabled = true) } else confirmingOff = true
        },
    )
    if (confirmingOff) {
        AlertDialog(
            onDismissRequest = { confirmingOff = false },
            icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.settings_delete_songs_for_good), style = MaterialTheme.typography.headlineSmallEmphasized) },
            text = {
                Text(
                    stringResource(R.string.settings_without_the_recycling_bin_deleting_a_song),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.successPulse()
                        confirmingOff = false
                        viewModel.update { it.copy(recycleBinEnabled = false) }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_turn_off)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingOff = false }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_keep_it_on)) }
            },
        )
    }
}

@Composable
internal fun RecyclingBinSettingsBlock(
    onOpenRecyclingBin: () -> Unit,
    viewModel: LibraryDisplaySettingsViewModel = hiltViewModel(),
) {
    val display by viewModel.display.collectAsStateWithLifecycle()
    val retention by viewModel.recycleBinRetentionDays.collectAsStateWithLifecycle()
    SettingsGroupedColumn {
        SettingsSubheader(stringResource(R.string.shell_recycling_bin))
        SettingsNavigationRow(
            icon = Icons.Filled.Delete,
            title = stringResource(R.string.settings_open_recycling_bin),
            subtitle = stringResource(R.string.settings_restore_or_remove_deleted_songs),
            onClick = onOpenRecyclingBin,
        )
        RecycleBinToggle(viewModel)
        FallbackRowVisibility(display?.recycleBinEnabled ?: true) {
            SettingsSliderRow(
                title = stringResource(R.string.settings_keep_deleted_songs_for),
                value = (retention ?: RecycleBinDefaultDays).coerceIn(1, 14).toFloat(),
                valueRange = 1f..14f,
                steps = 12,
                valueLabel = { days -> days.roundToInt().let { if (it == 1) "1 day" else "$it days" } },
                onValueCommit = { viewModel.setRecycleBinRetentionDays(it.roundToInt()) },
                enabled = retention != null,
            )
        }
    }
}

private const val RecycleBinDefaultDays = 3
