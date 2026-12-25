package com.tanos.inami.provider.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.model.OnlineService
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.InstalledProviders
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.data.metadata.sources.MetadataExtensions
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.TranslationProvider
import kotlinx.serialization.Serializable

/** Screen of the lossless library upgrade; owned by a provider with [ProviderCapability.LIBRARY_UPGRADE]. */
@Serializable
data object HigherQualitySongs : NavKey

@Serializable
data object PeerMessages : NavKey

@Serializable
data class PeerThread(val peer: String) : NavKey

@Serializable
data class PeerRoom(val room: String) : NavKey

@Serializable
data object PeerSharing : NavKey

@Serializable
data object PeerSharedSongs : NavKey

const val ACTION_OPEN_ROUTE_PREFIX = "com.tanos.inami.action.OPEN_ROUTE/"

val LocalOpenProviderRoute = staticCompositionLocalOf<(NavKey) -> Unit> { {} }

enum class ProviderSettingsSection { SOULSEEK, DOWNLOADS }

interface ProviderNavigator {
    fun open(key: NavKey)

    fun openSettings(section: ProviderSettingsSection)

    fun back()
}

enum class ServiceTone { OFF, ON, ATTENTION }

/** The one thing left to do before a service works. */
class ServiceStep(val label: String, val onClick: () -> Unit)

/** For a service whose only setting is on or off. */
class ServiceSwitch(val checked: Boolean, val onCheckedChange: (Boolean) -> Unit)

/** What the row of one service in Settings › Accounts & sources says. */
class ServiceStatus(
    val title: String,
    val icon: ImageVector,
    val line: String,
    val tone: ServiceTone,
    val step: ServiceStep? = null,
    val switch: ServiceSwitch? = null,
    val busy: Boolean = false,
)

/** UI a provider adds to the app. Every slot is optional; the play build has no providers, so none of it exists there. */
interface ProviderUi {
    val providerId: String

    /** Lower comes first wherever providers are listed. */
    val order: Int get() = 0

    /** Hosted once above the whole app, for pickers and status messages tied to the provider's background work. */
    @Composable
    fun Overlay() = Unit

    /** How the provider's service is doing, for its row in Settings › Accounts & sources; null while it isn't known. */
    @Composable
    fun serviceStatus(): ServiceStatus? = null

    /**
     * Takes over the results of this provider's own search filter while it can't search yet, e.g. signed out.
     * Returns true while it is showing; [onReady] reruns the search once it can.
     */
    @Composable
    fun SearchGate(modifier: Modifier, contentPadding: PaddingValues, onReady: () -> Unit): Boolean = false

    /** Signs in to the provider's own account (e.g. in a browser sheet); [onLoggedIn] gets the session to keep. */
    @Composable
    fun AccountLoginSheet(onDismiss: () -> Unit, onLoggedIn: (String) -> Unit) = Unit

    /** Rows of the provider's own settings page, laid out like those of any other settings page. */
    @Composable
    fun SettingsPage() = Unit

    @Composable
    fun ProfileSection(onOpen: (NavKey) -> Unit) = Unit

    @Composable
    fun profileBadgeCount(): Int = 0

    /** Whether [SetupCard] draws anything. The page needs the real number of cards to round the last one. */
    val hasSetupCard: Boolean get() = false

    /** One card on the setup guide's Engines page, at [index] of [count] stacked cards. */
    @Composable
    fun SetupCard(index: Int, count: Int) = Unit

    /** Screens the provider owns, added to the app's navigation. */
    fun EntryProviderScope<NavKey>.screens(navigator: ProviderNavigator) = Unit
}

/** Scans a QR code with the camera; only the full build has one, for adding plugin repositories. */
interface QrCodeScanner {
    /** Returns a launcher; [onScanned] gets the code's text once the user scans one. */
    @Composable
    fun rememberScanLauncher(onScanned: (String) -> Unit): () -> Unit
}

/** What the running build offers; read by the shell to show or hide provider features. */
data class ProviderEnvironment(
    val installed: InstalledProviders?,
    val uis: List<ProviderUi>,
    /** Enricher and translation choices this build can actually use; lists in settings and setup show only these. */
    val metadataLabels: Map<MetadataEnricherOption, String> = MetadataExtensions.BUILT_IN_LABELS,
    val translationProviders: Set<TranslationProvider> = setOf(TranslationProvider.MYMEMORY),
    val qrScanner: QrCodeScanner? = null,
) {
    fun supports(capability: ProviderCapability): Boolean = installed?.supports(capability) == true

    fun has(id: String): Boolean = installed?.has(id) == true

    val channel: DistributionChannel get() = installed?.channel ?: DistributionChannel.PLAY

    val hasProviders: Boolean get() = installed?.isEmpty == false
}

val LocalProviders = staticCompositionLocalOf { ProviderEnvironment(installed = null, uis = emptyList()) }

private val OnlineService.providerId: String
    get() = when (this) {
        OnlineService.YOUTUBE_MUSIC -> ProviderIds.YOUTUBE
        OnlineService.SPOTIFY -> ProviderIds.SPOTIFY
    }

val ProviderEnvironment.accountServices: List<OnlineService> get() = OnlineService.entries.filter { has(it.providerId) }

fun ProviderEnvironment.accountUi(service: OnlineService): ProviderUi? = uis.firstOrNull { it.providerId == service.providerId }
