package com.tanos.inami.feature.shell.settings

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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.TaildriveRepository
import com.tanos.inami.data.TaildriveUris
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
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

internal const val TaildriveSearchTitle = "Taildrive"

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
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    var editingStartFolder by rememberSaveable { mutableStateOf(false) }
    val tapAction = settings?.tapAction ?: TaildriveTapAction.STREAM
    val startFolder = settings?.startFolder

    SettingsSubheader("Taildrive")
    SettingsNavigationRow(
        icon = Icons.Rounded.FolderShared,
        title = TaildriveSearchTitle,
        subtitle = "Stream or save music a computer or NAS shares over Tailscale.",
        onClick = onOpenTaildrive,
    )
    Column(
        modifier = Modifier.fillMaxWidth().then(searchTargetModifier(TaildriveSearchTitle)),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedContent(
            targetState = tapAction,
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "taildriveTapAction",
        ) { action ->
            SettingsTitleRow(
                title = "When you tap a song",
                subtitle = when (action) {
                    TaildriveTapAction.STREAM -> "Plays straight from Taildrive. Nothing is stored on this phone."
                    TaildriveTapAction.DOWNLOAD_FIRST -> "Saves it to your download folder first, then plays the saved copy."
                },
                icon = Icons.Rounded.TouchApp,
            )
        }
        InamiConnectedChoiceGroup(
            options = TaildriveTapAction.entries,
            selected = tapAction,
            onSelect = { action ->
                haptic.toggleSwitch()
                viewModel.setTapAction(action)
            },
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
        title = "Start folder",
        subtitle = startFolder?.segments?.joinToString(" › ") ?: "Opens at the top, listing every device that shares.",
        actionLabel = "Change",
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
        title = { Text("Start folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "The folder Taildrive opens at, written as tailnet/device/share. " +
                        "You can also paste its http://100.100.100.100:8080 address.",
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
            TextButton(
                onClick = {
                    haptic.quickClick()
                    viewModel.saveStartFolder(input)
                },
                enabled = !checking,
                shapes = ButtonDefaults.shapes(),
            ) {
                if (checking) LoadingIndicator(Modifier.size(20.dp)) else Text("Save")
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
                ) { Text("Use the top") }
            } else {
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            }
        },
    )
}
