package com.tanos.inami

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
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
import com.tanos.inami.common.withAppLanguage
import com.tanos.inami.feature.shell.InamiAppContent
import com.tanos.inami.playback.UserInteractionClock
import com.tanos.inami.remote.android.RemoteHostController
import com.tanos.inami.remote.android.pairingAccessDescription
import androidx.compose.runtime.CompositionLocalProvider
import com.tanos.inami.data.metadata.sources.MetadataExtensions
import com.tanos.inami.designsystem.LocalLicenceDefinitions
import com.tanos.inami.data.PluginLinkInbox
import com.tanos.inami.data.external.ExternalPlayIntents
import com.tanos.inami.data.external.ExternalPlayRequest
import com.tanos.inami.data.external.ExternalPlayback
import com.tanos.inami.feature.widget.WidgetIntents
import com.tanos.inami.provider.InstalledProviders
import com.tanos.inami.provider.ui.QrCodeScanner
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.ProviderEnvironment
import com.tanos.inami.provider.ui.ProviderUi
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.InstalledSources
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var remoteHostController: Lazy<RemoteHostController>
    @Inject lateinit var installedProviders: InstalledProviders
    @Inject lateinit var providerUis: Set<@JvmSuppressWildcards ProviderUi>
    @Inject lateinit var metadataExtensions: MetadataExtensions
    @Inject lateinit var pluginLinks: PluginLinkInbox
    @Inject lateinit var externalPlayback: Lazy<ExternalPlayback>
    @Inject lateinit var qrScanner: Optional<QrCodeScanner>
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var interactionClock: UserInteractionClock
    private val notificationAction = mutableStateOf<String?>(null)
    private var contentComposed = false

    override fun onUserInteraction() {
        super.onUserInteraction()
        interactionClock.mark()
    }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        (application as InamiApplication).onActivityCreated()
        super.onCreate(savedInstanceState)
        notificationAction.value = actionFor(intent, fresh = savedInstanceState == null)
        val baseProviders = ProviderEnvironment(
            installed = installedProviders,
            uis = providerUis.sortedBy { it.order },
            metadataLabels = metadataExtensions.optionLabels,
            translationProviders = metadataExtensions.availableTranslations,
            qrScanner = qrScanner.getOrNull(),
        )
        val installedSources = settingsRepository.observeSettings()
            .map { it.installedSources }
            .distinctUntilChanged()
        keepSplashUntilComposed()
        setContent {
            var firstFrameReady by remember { mutableStateOf(false) }
            val sources by installedSources.collectAsStateWithLifecycle(InstalledSources())
            val providers = remember(sources) {
                baseProviders.copy(
                    metadataLabels = baseProviders.metadataLabels.filterKeys { it in sources.options },
                    translationProviders = baseProviders.translationProviders intersect sources.translations,
                )
            }
            CompositionLocalProvider(
                LocalProviders provides providers,
                LocalLicenceDefinitions provides R.raw.aboutlibraries,
            ) {
                InamiAppContent(
                    modifier = Modifier.semantics { testTagsAsResourceId = true },
                    notificationAction = notificationAction.value,
                    onNotificationActionConsumed = { notificationAction.value = null },
                    onContentComposed = { contentComposed = true },
                    onFirstFrameRendered = {
                        (application as InamiApplication).onFirstFrameRendered()
                        firstFrameReady = true
                    },
                )
            }
            if (firstFrameReady) {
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

    /** The splash leaves with the first drawn frame, so drawing waits for the settings: no empty frame in between. */
    private fun keepSplashUntilComposed() {
        val content = findViewById<View>(android.R.id.content)
        val deadline = SystemClock.uptimeMillis() + SPLASH_LIMIT_MS
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!contentComposed && SystemClock.uptimeMillis() < deadline) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationAction.value = actionFor(intent, fresh = true)
    }

    private fun actionFor(intent: Intent?, fresh: Boolean): String? {
        val fromHistory = (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        ExternalPlayIntents.parse(intent)?.let { request ->
            if (!fresh || fromHistory) return null
            externalPlayback.get().handle(request)
            val resumeOnly = request is ExternalPlayRequest.Search &&
                request.query.isBlank() && request.artist.isNullOrBlank() && request.title.isNullOrBlank()
            return if (resumeOnly) null else WidgetIntents.ACTION_OPEN_PLAYER
        }
        if (fresh && intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            android.widget.Toast.makeText(this, "Share a YouTube or YouTube Music song link to play it", android.widget.Toast.LENGTH_SHORT).show()
            return null
        }
        val repository = PluginLinkInbox.repositoryUrlFrom(intent?.data) ?: return intent?.action
        pluginLinks.offer(repository)
        return PluginLinkInbox.ACTION_OPEN_PLUGINS
    }

    @Composable
    private fun RemotePairingApproval(controller: RemoteHostController) {
        val settings by controller.settingsStore.settings.collectAsStateWithLifecycle()
        val pageOpen by com.tanos.inami.remote.ui.RemotePairingPromptOwner.shownOnPage.collectAsStateWithLifecycle()
        val prompt by controller.pendingPairing.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        var permissionHandled by rememberSaveable { mutableStateOf(false) }
        var explainNotifications by rememberSaveable { mutableStateOf(false) }
        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            controller.refreshPairingNotification()
        }
        LaunchedEffect(settings.enabled) {
            // A car has no notification shade to approve from; there the request shows inside Inami.
            if (settings.enabled && !permissionHandled && Build.VERSION.SDK_INT >= 33 &&
                !packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE) &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissionHandled = true
                val firstExplanation = withContext(Dispatchers.IO) {
                    val preferences = getSharedPreferences("inami_remote_pairing_ui", MODE_PRIVATE)
                    if (preferences.getBoolean("notifications_explained", false)) false
                    else {
                        preferences.edit().putBoolean("notifications_explained", true).commit()
                        true
                    }
                }
                explainNotifications = firstExplanation
            }
            if (!settings.enabled) explainNotifications = false
        }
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

    private companion object {
        /** Settings that can't be read must not leave the splash up for good. */
        const val SPLASH_LIMIT_MS = 1_000L
    }
}
