package com.tanos.inami.app

import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.tanos.inami.feature.shell.settings.remote.PairingRequestCard
import com.tanos.inami.feature.shell.settings.remote.RemoteHostSettingsController
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * A device asking to pair with this one, shown over any screen (D9, I12). Closing it only hides it: the
 * request stays answerable in Remote settings until it expires.
 */
@Composable
internal fun HostPairingDialog(host: RemoteHostSettingsController) {
    if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
    val state by host.state.collectAsStateWithLifecycle()
    val pageOpen by com.tanos.inami.remote.ui.RemotePairingPromptOwner.shownOnPage.collectAsStateWithLifecycle()
    // The Remote settings page shows the request itself while it is open (I12).
    if (pageOpen > 0) return
    val request = state.pendingPairing ?: return
    var hidden by remember { mutableStateOf<String?>(null) }
    if (hidden == request.requestId) return
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = { hidden = request.requestId }) {
        androidx.compose.foundation.layout.Box(Modifier.widthIn(min = 320.dp, max = 460.dp)) {
            PairingRequestCard(
                request = request,
                onAllow = { scope.launch { host.approvePairing(request.requestId) } },
                onDeny = { scope.launch { host.denyPairing(request.requestId) } },
            )
        }
    }
}
