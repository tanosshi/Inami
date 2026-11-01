package com.tanos.inami.feature.shell.settings

import android.content.ClipData
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dataset
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LastFmLinks
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.AppUpdateRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.externalaudio.UsbDriverInfo
import com.tanos.inami.feature.shell.BuildConfig
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"

private val HeroShape = RoundedCornerShape(32.dp)
private val HeroInset = 12.dp
private val TileShape = RoundedCornerShape(20.dp)
private val CardShape = RoundedCornerShape(28.dp)
private val TileOuterCorner = 28.dp
private val TileInnerCorner = 8.dp
private val TileGap = 6.dp
private val StatusShapeSize = 56.dp

internal sealed interface DriverVersionState {
    data object Loading : DriverVersionState
    data class Loaded(val version: String) : DriverVersionState {
        val release: String get() = version.substringBefore('+')
        val build: String? get() = version.substringAfter('+', "").takeIf(String::isNotEmpty)
    }
    data object Unavailable : DriverVersionState
}

internal sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data class Done(val result: AppUpdateCheck) : UpdateStatus
    data class Failed(val message: String) : UpdateStatus
}

internal data class AboutUiState(
    val driver: DriverVersionState = DriverVersionState.Loading,
    val update: UpdateStatus = UpdateStatus.Idle,
)

@HiltViewModel
class AboutViewModel @Inject constructor(
    private val appUpdateRepository: AppUpdateRepository,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val _state = MutableStateFlow(AboutUiState())
    internal val state: StateFlow<AboutUiState> = _state.asStateFlow()

    private var checkJob: Job? = null

    init {
        viewModelScope.launch {
            val version = withContext(defaultDispatcher) { UsbDriverInfo.version }
            _state.update {
                it.copy(driver = version?.let(DriverVersionState::Loaded) ?: DriverVersionState.Unavailable)
            }
        }
    }

    fun checkForUpdates() {
        if (checkJob?.isActive == true) return
        _state.update { it.copy(update = UpdateStatus.Checking) }
        checkJob = viewModelScope.launch {
            val status = appUpdateRepository.checkForUpdate().fold(
                onSuccess = { UpdateStatus.Done(it) },
                onFailure = { UpdateStatus.Failed(it.toUserMessage("Couldn't reach GitHub. Try again later.")) },
            )
            _state.update { it.copy(update = status) }
        }
    }
}

@Composable
internal fun AboutSettings(viewModel: AboutViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    var showImageCredits by rememberSaveable { mutableStateOf(false) }
    var showDataSources by rememberSaveable { mutableStateOf(false) }
    var showLicences by rememberSaveable { mutableStateOf(false) }
    val providers = LocalProviders.current

    AboutHero(state.driver)

    SettingsSubheader("Highlights")
    ExpressiveHighlights()

    if (providers.channel == DistributionChannel.FULL) {
        SettingsSubheader("Updates")
        UpdateCard(
            status = state.update,
            onCheck = viewModel::checkForUpdates,
            onOpenRelease = uriHandler::openSafely,
        )
    }

    SettingsSubheader("Open source")
    OpenSourceTiles(onOpen = uriHandler::openSafely)

    SettingsSubheader("Credits & licences")
    SettingsNavigationRow(
        icon = Icons.Rounded.GraphicEq,
        title = "Last.fm",
        subtitle = "Powered by AudioScrobbler: scrobbles, charts, tags and listener counts",
        onClick = { uriHandler.openSafely(LastFmLinks.HOME) },
        iconContainer = MaterialTheme.colorScheme.primaryContainer,
        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
        trailing = { OpenIcon() },
    )
    if (providers.has(ProviderIds.YOUTUBE)) {
        SettingsNavigationRow(
            icon = Icons.Rounded.FastForward,
            title = "SponsorBlock",
            subtitle = "Skip segments by SponsorBlock contributors, sponsor.ajay.app",
            onClick = { uriHandler.openSafely(CreditLinks.SPONSORBLOCK) },
            trailing = { LicenceChip("CC BY-NC-SA 4.0") { uriHandler.openSafely(CreditLinks.SPONSORBLOCK_LICENSE) } },
        )
    }
    SettingsNavigationRow(
        icon = Icons.Rounded.Dataset,
        title = "Data sources",
        subtitle = "MusicBrainz, Cover Art Archive, LRCLIB and the other services Inami asks",
        onClick = { showDataSources = true },
        iconContainer = MaterialTheme.colorScheme.secondaryContainer,
        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
    )
    SettingsNavigationRow(
        icon = Icons.Rounded.PhotoLibrary,
        title = "Artist photos",
        subtitle = "Authors and licences of the Wikimedia Commons photos in your library",
        onClick = { showImageCredits = true },
        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
    )

    SettingsNavigationRow(
        icon = Icons.Rounded.Description,
        title = "Open-source licences",
        subtitle = "Every library in this build and its licence",
        onClick = { showLicences = true },
    )

    SettingsSubheader("Privacy")
    SettingsNavigationRow(
        icon = Icons.Rounded.PrivacyTip,
        title = "Privacy policy",
        subtitle = "What leaves your phone, to whom, and why",
        onClick = { uriHandler.openSafely(InamiConstants.PRIVACY_POLICY_URL) },
        trailing = { OpenIcon() },
    )

    if (showImageCredits) WikimediaCreditsSheet(onDismiss = { showImageCredits = false })
    if (showDataSources) DataSourcesSheet(onDismiss = { showDataSources = false })
    if (showLicences) OpenSourceLicencesSheet(onDismiss = { showLicences = false })
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AboutHero(driver: DriverVersionState) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticController.current
    val buildType = if (BuildConfig.DEBUG) "Debug build" else "Release build"

    var badgeTaps by rememberSaveable { mutableIntStateOf(0) }
    var badgePressed by remember { mutableStateOf(false) }

    val badgeScale by animateFloatAsState(
        targetValue = if (badgePressed) 1.22f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "badgeSpringScale",
    )

    val funTaglines = remember {
        listOf(
            "Local-first music, bit-perfect to your DAC",
            "Zero ads. Zero telemetry. 100% your music.",
            "Crafted with love for uncompressed audio.",
            "Every sample delivered bit-perfect as mastered.",
            "Direct USB HAL, bypasses Android resampler.",
        )
    }

    val currentTagline = funTaglines[(badgeTaps % funTaglines.size)]

    fun copy(text: String) {
        haptic.successPulse()
        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Inami version", text))) }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) toast(context, "Copied")
    }

    Surface(
        shape = HeroShape,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN).fillMaxWidth(),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                modifier = Modifier
                    .padding(top = 28.dp, start = 20.dp, end = 20.dp, bottom = 20.dp)
                    .animateContentSize(motion.spatial()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = badgeScale
                            scaleY = badgeScale
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            haptic.successPulse()
                            badgeTaps++
                            badgePressed = true
                            scope.launch {
                                delay(180)
                                badgePressed = false
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    MorphingOutputBadge(
                        icon = if (badgeTaps % 2 == 0) Icons.Rounded.GraphicEq else Icons.Rounded.Headphones,
                        mood = if (badgeTaps % 3 == 0) BadgeMood.DIRECT else BadgeMood.PHONE,
                        active = true,
                        container = colors.primary,
                        iconTint = colors.onPrimary,
                        level = { if (badgePressed) 0.85f else 0.25f },
                        size = 112.dp,
                        description = "Tap Inami logo for fun effects",
                    )
                }

                Text(
                    "Inami",
                    style = MaterialTheme.typography.displayMediumEmphasized,
                    modifier = Modifier.padding(top = 4.dp),
                )

                AnimatedContent(
                    targetState = currentTagline,
                    transitionSpec = {
                        (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.94f)) togetherWith
                            (fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 1.04f))
                    },
                    label = "aboutTagline",
                ) { tagline ->
                    Text(
                        tagline,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onPrimaryContainer.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                AnimatedVisibility(
                    visible = badgeTaps >= 5,
                    enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                    exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                ) {
                    Surface(
                        shape = MaterialShapes.Cookie12Sided.toShape(),
                        color = colors.tertiary,
                        contentColor = colors.onTertiary,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(
                                "Audiophile Easter Egg! 384kHz Master Mode",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(start = HeroInset, end = HeroInset, bottom = HeroInset),
                horizontalArrangement = Arrangement.spacedBy(TileGap),
            ) {
                InteractiveVersionTile(
                    label = "App version",
                    accent = colors.primary,
                    value = InamiConstants.APP_VERSION,
                    caption = buildType,
                    onCopy = { copy("Inami ${InamiConstants.APP_VERSION}") },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                InteractiveDacTile(
                    label = "DAC driver",
                    accent = colors.tertiary,
                    driver = driver,
                    onCopy = (driver as? DriverVersionState.Loaded)?.let { loaded ->
                        { copy("Inami DAC driver ${loaded.version}") }
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveHighlights() {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val highlights = remember {
        listOf(
            HighlightSpec("Bit-Perfect", "Direct USB HAL", Icons.Rounded.Headphones, MaterialShapes.Cookie12Sided, 0),
            HighlightSpec("Offline First", "No cloud lock-in", Icons.Rounded.Favorite, MaterialShapes.Sunny, 1),
            HighlightSpec("Hi-Res Audio", "Up to 384kHz / DSD", Icons.Rounded.GraphicEq, MaterialShapes.SoftBurst, 2),
            HighlightSpec("Pure Privacy", "Zero trackers", Icons.Rounded.PrivacyTip, MaterialShapes.Clover4Leaf, 3),
        )
    }

    LazyRow(
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(highlights, key = { it.title }) { spec ->
            var pressed by remember { mutableStateOf(false) }
            val scale by animateFloatAsState(
                targetValue = if (pressed) 0.94f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "highlightScale",
            )
            val containerColor = when (spec.accentIndex) {
                0 -> colors.primaryContainer
                1 -> colors.secondaryContainer
                2 -> colors.tertiaryContainer
                else -> colors.surfaceContainerHighest
            }
            val contentColor = when (spec.accentIndex) {
                0 -> colors.onPrimaryContainer
                1 -> colors.onSecondaryContainer
                2 -> colors.onTertiaryContainer
                else -> colors.onSurface
            }
            val shape = when (spec.accentIndex) {
                0 -> MaterialShapes.Cookie12Sided.toShape()
                1 -> MaterialShapes.Sunny.toShape()
                2 -> MaterialShapes.SoftBurst.toShape()
                else -> MaterialShapes.Clover4Leaf.toShape()
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceContainer,
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clickable {
                        haptic.quickClick()
                        pressed = true
                    },
            ) {
                LaunchedEffect(pressed) {
                    if (pressed) {
                        delay(120)
                        pressed = false
                    }
                }
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier.size(38.dp).background(containerColor, shape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(spec.icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text(spec.title, style = MaterialTheme.typography.labelLargeEmphasized)
                        Text(spec.subtitle, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private class HighlightSpec(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val polygon: RoundedPolygon,
    val accentIndex: Int,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InteractiveVersionTile(
    label: String,
    accent: Color,
    value: String,
    caption: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    Surface(
        onClick = {
            copied = true
            onCopy()
            scope.launch {
                delay(1800)
                copied = false
            }
        },
        shape = TileShape,
        color = colors.surfaceContainerLowest,
        modifier = modifier,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(accent, RoundedCornerShape(4.dp)))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                AnimatedContent(
                    targetState = copied,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "copiedState",
                ) { isCopied ->
                    if (isCopied) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Copied",
                            tint = colors.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = "Copy $label",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Text(
                value,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (copied) "Copied to clipboard!" else caption,
                style = MaterialTheme.typography.bodySmall,
                color = if (copied) colors.primary else colors.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InteractiveDacTile(
    label: String,
    accent: Color,
    driver: DriverVersionState,
    onCopy: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    val onClickAction: (() -> Unit)? = onCopy?.let { copyAction ->
        {
            copied = true
            copyAction()
            scope.launch {
                delay(1800)
                copied = false
            }
        }
    }

    val body: @Composable () -> Unit = {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(accent, RoundedCornerShape(4.dp)))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                if (onClickAction != null) {
                    AnimatedContent(
                        targetState = copied,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "dacCopied",
                    ) { isCopied ->
                        Icon(
                            if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copy $label",
                            tint = if (isCopied) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            AnimatedContent(
                targetState = driver,
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                contentKey = { it::class },
                label = "driverTile",
            ) { current ->
                when (current) {
                    DriverVersionState.Loading -> LoadingIndicator(Modifier.size(36.dp))
                    is DriverVersionState.Loaded -> Column {
                        Text(
                            current.release,
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = colors.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (copied) "Copied to clipboard!" else current.build?.let { "Build $it" } ?: "USB audio engine",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (copied) colors.primary else colors.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    DriverVersionState.Unavailable -> Column {
                        Text(
                            "Not loaded",
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = colors.error,
                            maxLines = 1,
                        )
                        Text(
                            "Native driver inactive",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                }
            }
        }
    }

    if (onClickAction != null) {
        Surface(onClick = onClickAction, shape = TileShape, color = colors.surfaceContainerLowest, modifier = modifier) { body() }
    } else {
        Surface(shape = TileShape, color = colors.surfaceContainerLowest, modifier = modifier) { body() }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdateCard(
    status: UpdateStatus,
    onCheck: () -> Unit,
    onOpenRelease: (String) -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val available = (status as? UpdateStatus.Done)?.result as? AppUpdateCheck.Available
    val buttonHeight = ButtonDefaults.MediumContainerHeight

    val initialStatus = remember { status }
    LaunchedEffect(status) {
        if (status !== initialStatus && status is UpdateStatus.Done) haptic.successPulse()
    }

    Surface(
        shape = CardShape,
        color = if (available != null) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN).fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp).animateContentSize(motion.spatial()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            AnimatedContent(
                targetState = status,
                contentKey = { it::class },
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.92f)) togetherWith
                        fadeOut(motion.fastEffects())
                },
                label = "updateStatus",
            ) { current -> UpdateStatusLine(current) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { haptic.quickClick(); onCheck() },
                    enabled = status !is UpdateStatus.Checking,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).height(buttonHeight),
                    contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(buttonHeight)))
                    Text(
                        when (status) {
                            is UpdateStatus.Failed -> "Try again"
                            is UpdateStatus.Done -> "Check again"
                            else -> "Check for updates"
                        },
                        style = ButtonDefaults.textStyleFor(buttonHeight),
                        modifier = Modifier.padding(start = ButtonDefaults.iconSpacingFor(buttonHeight)),
                    )
                }
                AnimatedVisibility(
                    visible = available != null,
                    enter = fadeIn(motion.effects()) + expandHorizontally(motion.spatial()),
                    exit = fadeOut(motion.fastEffects()) + shrinkHorizontally(motion.spatial()),
                ) {
                    FilledTonalButton(
                        onClick = {
                            haptic.quickClick()
                            available?.let { onOpenRelease(it.releaseUrl) }
                        },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.height(buttonHeight),
                        contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(buttonHeight)))
                        Text(
                            "Get it",
                            style = ButtonDefaults.textStyleFor(buttonHeight),
                            modifier = Modifier.padding(start = ButtonDefaults.iconSpacingFor(buttonHeight)),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdateStatusLine(status: UpdateStatus) {
    val colors = MaterialTheme.colorScheme
    val current = InamiConstants.APP_VERSION
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        when (status) {
            UpdateStatus.Idle -> {
                StatusShape(Icons.Rounded.SystemUpdate, MaterialShapes.Cookie9Sided, colors.secondaryContainer, colors.onSecondaryContainer)
                StatusText("Check GitHub for a newer release", "Inami only checks when you ask. You're on $current.")
            }
            UpdateStatus.Checking -> {
                LoadingIndicator(Modifier.size(StatusShapeSize))
                StatusText("Checking for updates.", "Asking GitHub for the latest release.")
            }
            is UpdateStatus.Done -> when (val result = status.result) {
                is AppUpdateCheck.Available -> {
                    StatusShape(Icons.Rounded.NewReleases, MaterialShapes.SoftBurst, colors.tertiary, colors.onTertiary)
                    StatusText("Inami ${result.version} is out", "You're on $current. Get it from GitHub.")
                }
                is AppUpdateCheck.UpToDate -> {
                    StatusShape(Icons.Rounded.CheckCircle, MaterialShapes.Cookie12Sided, colors.primary, colors.onPrimary)
                    StatusText("You're up to date", "$current is the latest release (${result.latestVersion}).")
                }
                AppUpdateCheck.NoReleases -> {
                    StatusShape(Icons.Rounded.Info, MaterialShapes.Cookie9Sided, colors.secondaryContainer, colors.onSecondaryContainer)
                    StatusText("No releases yet", "Nothing has been published on GitHub. You're on $current.")
                }
            }
            is UpdateStatus.Failed -> {
                StatusShape(Icons.Rounded.ErrorOutline, MaterialShapes.Cookie9Sided, colors.errorContainer, colors.onErrorContainer)
                StatusText("Couldn't check for updates", status.message, colors.error)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatusShape(icon: ImageVector, polygon: RoundedPolygon, container: Color, tint: Color) {
    PolygonIcon(icon, polygon.toShape(), container, tint, StatusShapeSize)
}

@Composable
private fun PolygonIcon(icon: ImageVector, shape: Shape, container: Color, tint: Color, size: Dp) {
    Box(
        modifier = Modifier.size(size).background(container, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.45f))
    }
}

@Composable
private fun StatusText(title: String, subtitle: String, subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = subtitleColor)
    }
}

private class LinkTileSpec(
    val icon: ImageVector,
    val title: String,
    val caption: String,
    val url: String,
    val polygon: RoundedPolygon,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OpenSourceTiles(onOpen: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val tiles = remember {
        listOf(
            LinkTileSpec(Icons.Rounded.Code, "Source code", "v${InamiConstants.APP_VERSION} on GitHub", InamiConstants.RELEASE_SOURCE_URL, MaterialShapes.Clover4Leaf),
            LinkTileSpec(Icons.Rounded.Gavel, "Licence", "GNU GPLv3", LICENSE_URL, MaterialShapes.Cookie6Sided),
            LinkTileSpec(Icons.Rounded.BugReport, "Report issue", "GitHub", "${InamiConstants.REPOSITORY_URL}/issues", MaterialShapes.Sunny),
        )
    }
    val accents = listOf(
        colors.primary to colors.onPrimary,
        colors.secondary to colors.onSecondary,
        colors.tertiary to colors.onTertiary,
    )
    Row(
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN).fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(TileGap),
    ) {
        tiles.forEachIndexed { index, tile ->
            val (container, content) = accents[index]
            val start = if (index == 0) TileOuterCorner else TileInnerCorner
            val end = if (index == tiles.lastIndex) TileOuterCorner else TileInnerCorner
            Surface(
                onClick = { haptic.quickClick(); onOpen(tile.url) },
                shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
                color = colors.surfaceContainer,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 18.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PolygonIcon(tile.icon, tile.polygon.toShape(), container, content, 52.dp)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(tile.title, style = MaterialTheme.typography.labelLargeEmphasized, textAlign = TextAlign.Center)
                        Text(
                            tile.caption,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LicenceChip(label: String, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    AssistChip(
        onClick = { haptic.quickClick(); onClick() },
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        shape = RoundedCornerShape(32.dp),
    )
}

@Composable
private fun OpenIcon() {
    Icon(
        Icons.AutoMirrored.Rounded.OpenInNew,
        contentDescription = "Opens in browser",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun toast(context: Context, text: String) {
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}
