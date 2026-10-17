package com.tanos.inami

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.shell.InamiAppContent
import com.tanos.inami.remote.android.RemoteHostController
import com.tanos.inami.remote.android.pairingAccessDescription
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var remoteHostController: Lazy<RemoteHostController>
    private val notificationAction = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)
        notificationAction.value = intent?.action
        setContent {
            var firstFrameReady by remember { mutableStateOf(false) }
            InamiAppContent(
                modifier = Modifier.semantics { testTagsAsResourceId = true },
                notificationAction = notificationAction.value,
                onNotificationActionConsumed = { notificationAction.value = null },
                onFirstFrameRendered = {
                    (application as InamiApplication).onFirstFrameRendered()
                    firstFrameReady = true
                },
            )
            if (com.tanos.inami.remote.RemoteFeatures.ENABLED && firstFrameReady) {
                val controller by produceState<RemoteHostController?>(null) {
                    value = withContext(Dispatchers.IO) {
                        // Optional Remote storage must not block rendering or crash the local app.
                        try { remoteHostController.get() }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { null }
                    }
                }
                controller?.let { RemotePairingApproval(it) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationAction.value = intent.action
    }

    @Composable
    private fun RemotePairingApproval(controller: RemoteHostController) {
        if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
        val settings by controller.settingsStore.settings.collectAsStateWithLifecycle()
        val pageOpen by com.tanos.inami.remote.ui.RemotePairingPromptOwner.shownOnPage.collectAsStateWithLifecycle()
        // The Remote settings page shows the request itself while it is open (I12).
        val prompt by controller.pendingPairing.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        var permissionHandled by rememberSaveable { mutableStateOf(false) }
        var explainNotifications by rememberSaveable { mutableStateOf(false) }
        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            controller.refreshPairingNotification()
        }
        LaunchedEffect(settings.enabled) {
            if (settings.enabled && !permissionHandled && Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissionHandled = true
                val firstExplanation = withContext(Dispatchers.IO) {
                    val preferences = getSharedPreferences("inami_remote_pairing_ui", MODE_PRIVATE)
                    if (preferences.getBoolean("notifications_explained", false)) false
                    else {
                        // Remember the explanation across cold starts, including Later or a denial.
                        preferences.edit().putBoolean("notifications_explained", true).commit()
                        true
                    }
                }
                explainNotifications = firstExplanation
            }
            if (!settings.enabled) explainNotifications = false
        }
        // The prompt also works when notifications are unavailable or declined.
        MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
            val request = prompt?.takeIf { pageOpen == 0 }
            if (request != null && settings.enabled) {
                key(request.challenge.requestId) {
                    var busy by remember { mutableStateOf(false) }
                    var error by remember { mutableStateOf<String?>(null) }
                    val deny = { if (!busy) controller.deny(request.challenge.requestId); Unit }
                    AlertDialog(
                        onDismissRequest = deny,
                        title = { Text("Allow this device to connect?") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(request.client.name.filterNot(Char::isISOControl))
                                Text(request.client.platform.name.lowercase().replaceFirstChar(Char::uppercase))
                                Text("Access: " + pairingAccessDescription(request))
                                Text("Compare this code on both devices:")
                                Text(request.challenge.code.chunked(3).joinToString(" "), style = MaterialTheme.typography.headlineMedium)
                                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            }
                        },
                        confirmButton = {
                            TextButton(enabled = !busy, onClick = {
                                busy = true
                                scope.launch {
                                    try {
                                        if (!controller.approveRequested(request.challenge.requestId, request.challenge.code))
                                            error = "This request has expired. Connect again from the other device."
                                    } catch (cancelled: CancellationException) { throw cancelled }
                                    catch (_: Exception) { error = "Could not save pairing. Please try again." }
                                    finally { busy = false }
                                }
                            }) { Text("Allow") }
                        },
                        dismissButton = { TextButton(enabled = !busy, onClick = deny) { Text("Deny") } },
                    )
                }
            } else if (explainNotifications && settings.enabled) {
                AlertDialog(
                    onDismissRequest = { explainNotifications = false },
                    title = { Text("Show pairing requests?") },
                    text = { Text("Notifications let you approve nearby devices while Inami is in the background. You can also approve requests inside Inami.") },
                    confirmButton = {
                        TextButton(onClick = {
                            explainNotifications = false
                            if (Build.VERSION.SDK_INT >= 33) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }) { Text("Enable notifications") }
                    },
                    dismissButton = { TextButton(onClick = { explainNotifications = false }) { Text("Later") } },
                )
            }
        }
    }
}
