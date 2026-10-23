package com.tanos.inami.feature.shell.setup

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.designsystem.LocalHapticController
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmWarmupState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.profile.component.LastFmHero
import com.tanos.inami.feature.profile.component.LastFmStage
import com.tanos.inami.feature.profile.viewmodel.LastFmAuthState
import com.tanos.inami.feature.profile.viewmodel.LastFmConnectViewModel
import com.tanos.inami.model.AppSettings
import java.text.NumberFormat

private val connectedSatellites = listOf(
    OrbitSatellite(Icons.Rounded.Settings, MaterialShapes.Cookie6Sided),
    OrbitSatellite(Icons.Rounded.GraphicEq, MaterialShapes.Pill),
    OrbitSatellite(Icons.Rounded.AutoAwesome, MaterialShapes.Clover4Leaf),
    OrbitSatellite(Icons.Rounded.Favorite, MaterialShapes.Heart),
)

@Composable
internal fun SetupLastFmPage(
    settings: AppSettings,
    viewModel: SetupViewModel,
    lastFm: LastFmConnectViewModel,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val motion = InamiMotion.current
    val authState by lastFm.authState.collectAsStateWithLifecycle()
    val profile by lastFm.profile.collectAsStateWithLifecycle()
    var openedToken by rememberSaveable { mutableStateOf<String?>(null) }
    var leftForBrowser by rememberSaveable { mutableStateOf(false) }
    val awaiting = authState as? LastFmAuthState.AwaitingApproval
    // The sign-in response carries the remote picture; the stored profile can briefly point at a local copy that
    // isn't written yet, so the remote one stays as a fallback.
    var signInAvatar by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(awaiting?.request?.token) {
        val request = awaiting?.request ?: return@LaunchedEffect
        if (request.token != openedToken) {
            openedToken = request.token
            openBrowser(context, request.authorizeUrl)
        }
    }
    // The account is accepted as it is: the "Is this you" step of the profile screen is skipped here.
    LaunchedEffect(authState) {
        when (val state = authState) {
            is LastFmAuthState.Verification -> {
                state.data.profile.avatarUrl?.takeIf(String::isNotBlank)?.let { signInAvatar = it }
                if (!state.isConfirming && state.errorMessage == null) lastFm.confirmConnection()
            }
            LastFmAuthState.Connected -> lastFm.consumeConnected()
            else -> Unit
        }
    }
    LaunchedEffect(profile.isLoggedIn, profile.username) {
        if (!profile.isLoggedIn) return@LaunchedEffect
        viewModel.onLastFmConnected(profile.username)
        if (profile.avatarUrl.isNullOrBlank()) lastFm.refreshProfile()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        leftForBrowser = authState is LastFmAuthState.AwaitingApproval
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (leftForBrowser && authState is LastFmAuthState.AwaitingApproval) lastFm.completeAuth(automatic = true)
        leftForBrowser = false
    }

    AnimatedContent(
        targetState = profile.isLoggedIn,
        transitionSpec = { (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.94f)) togetherWith fadeOut(motion.fastEffects()) },
        label = "setupLastFmConnected",
        modifier = modifier.fillMaxSize(),
    ) { connected ->
        if (connected) {
            ConnectedContent(
                username = profile.username,
                avatarUrl = profile.avatarUrl?.takeIf(String::isNotBlank) ?: signInAvatar,
                fallbackAvatarUrl = signInAvatar,
                settings = settings,
                viewModel = viewModel,
                onSignOut = lastFm::signOut,
            )
        } else {
            ConnectContent(
                authState = authState,
                onConnect = lastFm::requestAuth,
                onCheck = { lastFm.completeAuth() },
                onReopen = { awaiting?.request?.authorizeUrl?.let { openBrowser(context, it) } },
                onCancel = lastFm::cancelConnection,
                onSkip = onNext,
            )
        }
    }
}

@Composable
private fun ConnectContent(
    authState: LastFmAuthState,
    onConnect: () -> Unit,
    onCheck: () -> Unit,
    onReopen: () -> Unit,
    onCancel: () -> Unit,
    onSkip: () -> Unit,
) {
    val stage = when (authState) {
        LastFmAuthState.Idle, LastFmAuthState.Connected -> LastFmStage.CONNECT
        LastFmAuthState.Requesting -> LastFmStage.OPENING
        is LastFmAuthState.AwaitingApproval -> LastFmStage.APPROVE
        is LastFmAuthState.Verification -> LastFmStage.VERIFY
        is LastFmAuthState.Error -> LastFmStage.ERROR
    }
    val busy = authState is LastFmAuthState.Requesting ||
        (authState as? LastFmAuthState.AwaitingApproval)?.isChecking == true ||
        authState is LastFmAuthState.Verification
    SetupPageLayout(
        page = SetupPage.LAST_FM,
        title = "Log in to Last.fm?",
        subtitle = "Optional, and you can do it later from your profile.",
        hero = { compact ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                LastFmHero(
                    stage = stage,
                    avatarUrl = (authState as? LastFmAuthState.Verification)?.data?.profile?.avatarUrl,
                    busy = busy,
                    modifier = if (compact) Modifier.size(104.dp) else Modifier,
                )
            }
        },
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SetupFeatureLine(Icons.Rounded.Podcasts, "Scrobbling", "Every song you finish is saved to your profile")
                SetupFeatureLine(Icons.Rounded.Shuffle, "Personal picks", "Smart Shuffle and Home learn what you like")
                SetupFeatureLine(Icons.Rounded.History, "Your history", "On this day, stats and Rediscover from past years")
                SetupFeatureLine(Icons.Rounded.Favorite, "Loved tracks", "Likes stay in sync both ways")
            }
        }
        when (authState) {
            is LastFmAuthState.AwaitingApproval -> {
                SetupNote(
                    icon = Icons.Rounded.Schedule,
                    text = if (authState.notApprovedYet) {
                        "Last.fm hasn't seen your approval yet. Allow access in the browser, then check again."
                    } else {
                        "Allow Inami in the browser that just opened, then come back here."
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                    OutlinedButton(onClick = onReopen, shapes = ButtonDefaults.shapes()) { Text("Open again") }
                    Button(onClick = onCheck, enabled = !authState.isChecking, shapes = ButtonDefaults.shapes()) { Text("I approved it") }
                }
            }
            is LastFmAuthState.Verification -> SetupNote(Icons.Rounded.Person, "Signing in as ${authState.data.profile.username}")
            else -> {
                if (authState is LastFmAuthState.Error) {
                    SetupNote(Icons.AutoMirrored.Rounded.Login, authState.message, tone = MaterialTheme.colorScheme.errorContainer)
                }
                SetupSegmentedColumn {
                    SetupChoiceCard(
                        corners = OuterCorners.stacked(0, 2),
                        selected = false,
                        radio = true,
                        icon = Icons.AutoMirrored.Rounded.Login,
                        title = if (authState is LastFmAuthState.Error) "Try again" else "Log in with Last.fm",
                        description = "Opens Last.fm in your browser to approve Inami.",
                        enabled = authState !is LastFmAuthState.Requesting,
                        onClick = onConnect,
                    )
                    SetupChoiceCard(
                        corners = OuterCorners.stacked(1, 2),
                        selected = false,
                        radio = true,
                        icon = Icons.Rounded.WifiOff,
                        title = "Not now",
                        description = "Inami works fully without an account.",
                        onClick = onSkip,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectedContent(
    username: String,
    avatarUrl: String?,
    fallbackAvatarUrl: String?,
    settings: AppSettings,
    viewModel: SetupViewModel,
    onSignOut: () -> Unit,
) {
    val warmup by viewModel.lastFmWarmupState.collectAsStateWithLifecycle()
    val history by viewModel.lastFmHistoryState.collectAsStateWithLifecycle()
    SetupPageLayout(
        page = SetupPage.LAST_FM,
        title = "Hi, $username",
        subtitle = "Your library is ready, we're almost done with the setup.",
        hero = { compact ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val size = if (compact) HeroMainSizeCompact else HeroMainSize
                SetupOrbitHero(
                    mainShape = MaterialShapes.Cookie9Sided,
                    mainSize = size,
                    satellites = connectedSatellites,
                ) {
                    ArtworkImage(
                        model = avatarUrl,
                        contentDescription = "$username's profile picture",
                        modifier = Modifier.size(size * 0.62f),
                        shape = CircleShape,
                        requestSizePx = AVATAR_PX,
                        fallbackModel = fallbackAvatarUrl?.takeIf { it != avatarUrl },
                        fallbackIcon = {
                            Icon(
                                Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.fillMaxSize().padding(18.dp),
                            )
                        },
                    )
                }
            }
        },
    ) {
        BackgroundDataCard(warmup, history) { action ->
            when (action) {
                HistoryAction.PAUSE -> viewModel.pauseLastFmHistory(username)
                HistoryAction.RESUME -> viewModel.resumeLastFmHistory(username)
                HistoryAction.START -> viewModel.startLastFmHistory(username)
            }
        }
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 1,
                icon = Icons.Rounded.Podcasts,
                title = "Scrobble what I play",
                description = "Send what you play to your profile.",
                checked = settings.scrobblingEnabled,
                onCheckedChange = { enabled -> viewModel.setScrobbling(enabled) },
            )
        }
        TextButton(onClick = onSignOut, shapes = ButtonDefaults.shapes()) { Text("Use a different account") }
    }
}

private enum class HistoryAction(val label: String) { PAUSE("Pause"), RESUME("Resume"), START("Download") }

private class DataStatus(val text: String, val icon: ImageVector?, val action: HistoryAction? = null, val progress: Float? = null)

@Composable
private fun BackgroundDataCard(
    warmup: LastFmWarmupState,
    history: LastFmHistoryImportState,
    onHistoryAction: (HistoryAction) -> Unit,
) {
    val formatter = remember { NumberFormat.getIntegerInstance() }
    val profile = when (warmup) {
        is LastFmWarmupState.Running -> DataStatus("Getting your profile ready · ${warmup.completed} of ${warmup.total}", null)
        is LastFmWarmupState.Done -> DataStatus("Profile, top artists and loved tracks are ready", Icons.Rounded.CheckCircle)
        is LastFmWarmupState.Failed -> DataStatus("Your profile will finish loading later", Icons.Rounded.Schedule)
        LastFmWarmupState.Idle -> DataStatus("Getting your profile ready", null)
    }
    val scrobbles = when (history) {
        is LastFmHistoryImportState.Downloading -> DataStatus(
            text = buildString {
                append("Downloading scrobbles · ${formatter.format(history.downloaded)}")
                history.expectedTotal?.let { append(" of ${formatter.format(it)}") }
            },
            icon = null,
            action = HistoryAction.PAUSE,
            progress = history.expectedTotal?.takeIf { it > 0 }?.let { (history.downloaded.toFloat() / it).coerceIn(0f, 1f) },
        )
        is LastFmHistoryImportState.Building ->
            DataStatus("Organising ${formatter.format(history.downloaded)} scrobbles", null, HistoryAction.PAUSE)
        is LastFmHistoryImportState.Preparing -> DataStatus("Preparing your scrobble history", null, HistoryAction.PAUSE)
        is LastFmHistoryImportState.Retrying -> DataStatus("Retrying the scrobble download", null, HistoryAction.PAUSE)
        is LastFmHistoryImportState.WaitingForNetwork ->
            DataStatus("Scrobble history downloads once you're on Wi-Fi", Icons.Rounded.WifiOff, HistoryAction.PAUSE)
        is LastFmHistoryImportState.Paused -> DataStatus(
            text = "Scrobble download paused · ${formatter.format(history.downloaded)} saved",
            icon = Icons.Rounded.PauseCircle,
            action = HistoryAction.RESUME,
            progress = history.expectedTotal?.takeIf { it > 0 }?.let { (history.downloaded.toFloat() / it).coerceIn(0f, 1f) },
        )
        is LastFmHistoryImportState.Completed -> DataStatus("${formatter.format(history.downloaded)} scrobbles saved", Icons.Rounded.CheckCircle)
        is LastFmHistoryImportState.Partial -> DataStatus("Most of your scrobbles are saved", Icons.Rounded.CheckCircle)
        is LastFmHistoryImportState.Failed -> DataStatus(
            text = "The scrobble download stopped",
            icon = Icons.Rounded.ErrorOutline,
            action = if (history.canResume) HistoryAction.RESUME else HistoryAction.START,
        )
        LastFmHistoryImportState.NotDownloaded -> DataStatus("Your scrobble history isn't downloaded yet", Icons.Rounded.History, HistoryAction.START)
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DataLine(profile)
            DataLine(scrobbles, onAction = onHistoryAction)
            Text(
                "No need to wait here. Your scrobbles keep downloading in the background, and the activity " +
                    "indicator shows the progress after setup.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DataLine(status: DataStatus, onAction: (HistoryAction) -> Unit = {}) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AnimatedContent(
                targetState = status.icon,
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "setupLastFmDataLine",
            ) { icon ->
                if (icon == null) {
                    LoadingIndicator(modifier = Modifier.size(24.dp))
                } else {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                }
            }
            Text(status.text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            val action = status.action
            if (action != null) {
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        onAction(action)
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        when (action) {
                            HistoryAction.PAUSE -> Icons.Rounded.Pause
                            HistoryAction.RESUME, HistoryAction.START -> Icons.Rounded.PlayArrow
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(action.label, modifier = Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        status.progress?.let { fraction ->
            if (status.action == HistoryAction.PAUSE) {
                LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private fun openBrowser(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private const val AVATAR_PX = 512
