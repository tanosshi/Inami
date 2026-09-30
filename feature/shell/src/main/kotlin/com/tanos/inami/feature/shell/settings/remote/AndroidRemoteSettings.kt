package com.tanos.inami.feature.shell.settings.remote

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.shell.remote.RemoteClientViewModel
import com.tanos.inami.platform.inamiLayoutModeForWidth

/**
 * Remote settings on Android (FOCUS §125, D13): the same page as on desktop, with both sides: other devices
 * this phone controls or plays from, and sharing this phone. The layout follows the window width (I10).
 */
@Composable
fun AndroidRemoteSettings(
    modifier: Modifier = Modifier,
    viewModel: AndroidRemoteSettingsViewModel = hiltViewModel(),
    clientViewModel: RemoteClientViewModel = hiltViewModel(),
) {
    if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
    val client by clientViewModel.clientSettings.collectAsStateWithLifecycle()
    BoxWithConstraints(modifier) {
        RemoteSettingsContent(
            client = client,
            host = viewModel,
            layoutMode = inamiLayoutModeForWidth(maxWidth.value),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
