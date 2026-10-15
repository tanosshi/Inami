package com.tanos.inami.feature.shell

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.externalaudio.UsbAudioDeviceInfo
import com.tanos.inami.playback.external.ExternalAudioOutputCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class DacRoutingPromptViewModel @Inject constructor(
    private val coordinator: ExternalAudioOutputCoordinator,
) : ViewModel() {
    val pending: StateFlow<UsbAudioDeviceInfo?> = coordinator.pendingAsk

    fun answer(deviceId: String, direct: Boolean) = coordinator.answerAsk(deviceId, direct)
}

@Composable
internal fun DacRoutingPromptHost(viewModel: DacRoutingPromptViewModel = hiltViewModel()) {
    val device by viewModel.pending.collectAsStateWithLifecycle()
    val pending = device ?: return
    val haptic = LocalHapticController.current
    LaunchedEffect(pending.id) { haptic.elasticBounce() }
    AlertDialog(
        onDismissRequest = { viewModel.answer(pending.id, direct = false) },
        icon = { Icon(Icons.Rounded.Usb, contentDescription = null) },
        title = { Text("Play through ${pending.displayName}?") },
        text = {
            Text(
                "Direct playback sends music straight to the DAC, bypassing Android's mixer. " +
                    "Phone audio keeps Android's volume and effects. Inami asks again next time it's plugged in.",
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.quickClick()
                    viewModel.answer(pending.id, direct = true)
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text("Play directly") }
        },
        dismissButton = {
            TextButton(
                onClick = { viewModel.answer(pending.id, direct = false) },
                shapes = ButtonDefaults.shapes(),
            ) { Text("Use phone audio") }
        },
    )
}
