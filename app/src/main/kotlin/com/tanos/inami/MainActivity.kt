package com.tanos.inami

import com.tanos.inami.designsystem.component.AppMessages
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tanos.inami.common.withAppLanguage
import com.tanos.inami.feature.shell.InamiAppContent
import com.tanos.inami.playback.UserInteractionClock
import com.tanos.inami.remote.android.RemoteHostController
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
                    overlay = { if (firstFrameReady) RemotePairing() },
                )
            }
        }
    }

    @Composable
    private fun RemotePairing() {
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
            AppMessages.show("Share a YouTube or YouTube Music song link to play it")
            return null
        }
        val repository = PluginLinkInbox.repositoryUrlFrom(intent?.data) ?: return intent?.action
        pluginLinks.offer(repository)
        return PluginLinkInbox.ACTION_OPEN_PLUGINS
    }

    private companion object {
        /** Settings that can't be read must not leave the splash up for good. */
        const val SPLASH_LIMIT_MS = 1_000L
    }
}
