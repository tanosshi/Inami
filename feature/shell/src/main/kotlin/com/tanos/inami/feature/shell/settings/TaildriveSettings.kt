package com.tanos.inami.feature.shell.settings

import androidx.compose.material3.Button
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.ServerLibraryRepository
import com.tanos.inami.data.TaildriveRepository
import com.tanos.inami.data.TaildriveUris
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.feature.library.servers.ServerLibraryNote
import com.tanos.inami.feature.library.servers.ServerLibrarySwitch
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.TaildrivePath
import com.tanos.inami.model.TaildriveSettings
import com.tanos.inami.model.TaildriveTapAction
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal sealed interface StartFolderCheck {
    data object Idle : StartFolderCheck
    data object Checking : StartFolderCheck
    data object Saved : StartFolderCheck
    data class Failed(val message: String) : StartFolderCheck
}

@HiltViewModel
internal class TaildriveSettingsViewModel @Inject constructor(
    private val repository: TaildriveRepository,
) : ViewModel() {
    val settings: StateFlow<TaildriveSettings?> =
        repository.observeSettings().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _check = MutableStateFlow<StartFolderCheck>(StartFolderCheck.Idle)
    val check: StateFlow<StartFolderCheck> = _check.asStateFlow()
    private var checkJob: Job? = null

    fun setTapAction(action: TaildriveTapAction) {
        viewModelScope.launch { repository.setTapAction(action) }
    }

    fun saveStartFolder(input: String) {
        val path = TaildriveUris.parse(input)
        if (path == null || path.depth == 0) {
            clearStartFolder()
            return
        }
        checkJob?.cancel()
        _check.value = StartFolderCheck.Checking
        checkJob = viewModelScope.launch {
            _check.value = try {
                repository.list(path)
                repository.setStartFolder(path)
                StartFolderCheck.Saved
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                StartFolderCheck.Failed(error.userMessage ?: "Couldn't open that folder.")
            }
        }
    }

    fun clearStartFolder() {
        checkJob?.cancel()
        viewModelScope.launch {
            repository.setStartFolder(null)
            _check.value = StartFolderCheck.Saved
        }
    }

    fun resetCheck() {
        checkJob?.cancel()
        _check.value = StartFolderCheck.Idle
    }
}

@Composable
internal fun TaildriveSettings(
    onOpenTaildrive: () -> Unit,
    viewModel: TaildriveSettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    var editingStartFolder by rememberSaveable { mutableStateOf(false) }
    val tapAction = settings?.tapAction ?: TaildriveTapAction.STREAM
    val startFolder = settings?.startFolder

    SettingsNavigationRow(
        icon = Icons.Rounded.FolderShared,
        title = stringResource(R.string.settings_browse_taildrive),
        subtitle = stringResource(R.string.settings_folders_your_other_devices_share),
        onClick = onOpenTaildrive,
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ServerLibrarySwitch(
            sourceId = ServerLibraryRepository.TAILDRIVE,
            icon = { SettingsRowIcon(title = "In your library", icon = Icons.Rounded.LibraryMusic) },
        )
        ServerLibraryNote()
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedContent(
            targetState = tapAction,
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "taildriveTapAction",
        ) { action ->
            SettingsTitleRow(
                title = stringResource(R.string.settings_when_you_tap_a_song),
                subtitle = when (action) {
                    TaildriveTapAction.STREAM -> stringResource(R.string.settings_stream_without_saving)
                    TaildriveTapAction.DOWNLOAD_FIRST -> stringResource(R.string.settings_save_to_downloads_then_play)
                },
                icon = Icons.Rounded.TouchApp,
            )
        }
        InamiConnectedChoiceGroup(
            options = TaildriveTapAction.entries,
            selected = tapAction,
            onSelect = viewModel::setTapAction,
            label = { action ->
                when (action) {
                    TaildriveTapAction.STREAM -> "Stream"
                    TaildriveTapAction.DOWNLOAD_FIRST -> "Save first"
                }
            },
            icon = { action ->
                when (action) {
                    TaildriveTapAction.STREAM -> Icons.Rounded.PlayArrow
                    TaildriveTapAction.DOWNLOAD_FIRST -> Icons.Rounded.SaveAlt
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    SettingsActionRow(
        title = stringResource(R.string.settings_start_folder),
        subtitle = startFolder?.segments?.joinToString(" › ") ?: stringResource(R.string.settings_top_level),
        actionLabel = stringResource(R.string.settings_change),
        onClick = { editingStartFolder = true },
        icon = Icons.Rounded.PushPin,
    )

    if (editingStartFolder) {
        TaildriveStartFolderDialog(
            current = startFolder,
            viewModel = viewModel,
            onDismiss = {
                editingStartFolder = false
                viewModel.resetCheck()
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TaildriveStartFolderDialog(
    current: TaildrivePath?,
    viewModel: TaildriveSettingsViewModel,
    onDismiss: () -> Unit,
) {
    val check by viewModel.check.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    var input by rememberSaveable { mutableStateOf(current?.key.orEmpty()) }
    val checking = check == StartFolderCheck.Checking
    LaunchedEffect(check) {
        if (check == StartFolderCheck.Saved) {
            haptic.successPulse()
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
        title = { Text(stringResource(R.string.settings_start_folder), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.settings_tailnet_device_share_or_a_100_100),
                    style = MaterialTheme.typography.bodyMedium,
                )
                val failure = (check as? StartFolderCheck.Failed)?.message
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        if (failure != null) viewModel.resetCheck()
                    },
                    placeholder = { Text("example.ts.net/nas/music") },
                    singleLine = true,
                    enabled = !checking,
                    isError = failure != null,
                    supportingText = failure?.let { message -> { Text(message) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { viewModel.saveStartFolder(input) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.quickClick()
                    viewModel.saveStartFolder(input)
                },
                enabled = !checking,
                shapes = ButtonDefaults.shapes(),
            ) {
                if (checking) LoadingIndicator(Modifier.size(20.dp)) else Text(stringResource(R.string.settings_save))
            }
        },
        dismissButton = {
            if (current != null) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        viewModel.clearStartFolder()
                    },
                    enabled = !checking,
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_use_the_top)) }
            } else {
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
            }
        },
    )
}
