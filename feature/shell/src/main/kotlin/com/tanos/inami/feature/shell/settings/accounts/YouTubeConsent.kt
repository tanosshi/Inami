package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.YouTubeLogo
import com.tanos.inami.model.FeatureId

/**
 * Turns YouTube on after the person agreed to its terms and whatever it still lacks is there. The returned function
 * takes what to do once it is on, such as opening a sign-in that needs it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun rememberTurnOnYouTube(viewModel: SettingsViewModel = hiltViewModel()): (then: () -> Unit) -> Unit {
    val haptic = LocalHapticController.current
    val health = LocalFeatureHealth.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val then = pending
    LaunchedEffect(then != null) { if (then != null) haptic.sectionOpen() }
    if (then != null) {
        AlertDialog(
            onDismissRequest = { pending = null },
            icon = { Icon(YouTubeLogo, contentDescription = null) },
            title = { Text("Turn on YouTube?") },
            text = {
                Text(
                    "Online search and streaming use YouTube through NewPipe. " +
                        "Only turn this on where your use complies with applicable laws and YouTube's terms.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        pending = null
                        health.turnOn(FeatureId.YOUTUBE) {
                            viewModel.setStreamingEnabled(true)
                            then()
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Turn on") }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }
    return remember { { pending = it } }
}
