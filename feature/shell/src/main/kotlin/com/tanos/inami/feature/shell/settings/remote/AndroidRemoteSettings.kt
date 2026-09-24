package com.tanos.inami.feature.shell.settings.remote

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.platform.InamiLayoutMode

/**
 * Remote settings on Android (FOCUS §125): this device can host, so the full host section shows;
 * controlling other devices from Android is not available yet.
 */
@Composable
fun AndroidRemoteSettings(
    modifier: Modifier = Modifier,
    viewModel: AndroidRemoteSettingsViewModel = hiltViewModel(),
) {
    RemoteSettingsContent(
        client = null,
        host = viewModel,
        layoutMode = InamiLayoutMode.Compact,
        modifier = modifier,
    )
}
