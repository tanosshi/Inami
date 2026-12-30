package com.tanos.inami.feature.shell.settings.accounts

import com.tanos.inami.designsystem.component.InamiConfirmDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.shell.R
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
        InamiConfirmDialog(
            title = stringResource(R.string.settings_turn_on_youtube),
            text = stringResource(R.string.settings_online_search_and_streaming_use_youtube),
            confirmLabel = stringResource(R.string.shell_turn_on),
            onConfirm = {
                pending = null
                health.turnOn(FeatureId.YOUTUBE) {
                    viewModel.setStreamingEnabled(true)
                    then()
                }
            },
            onDismiss = { pending = null },
            icon = YouTubeLogo,
        )
    }
    return remember { { pending = it } }
}
