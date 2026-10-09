package com.tanos.inami.feature.profile.screen

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.AuthRequest
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.profile.component.LastFmHero
import com.tanos.inami.feature.profile.component.LastFmStage
import com.tanos.inami.feature.profile.viewmodel.AvatarPaletteViewModel
import com.tanos.inami.feature.profile.viewmodel.LastFmAuthState
import com.tanos.inami.feature.profile.viewmodel.LastFmConnectViewModel
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.model.ProfileUiState
import java.net.URLEncoder

@Composable
fun LastFmConnectScreen(
    modifier: Modifier = Modifier,
    onConnected: () -> Unit = {},
    onCancelled: () -> Unit = onConnected,
    viewModel: LastFmConnectViewModel = hiltViewModel(),
    paletteViewModel: AvatarPaletteViewModel = hiltViewModel(),
) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val storedProfile by viewModel.profile.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val seedColor by paletteViewModel.seedColor.collectAsStateWithLifecycle()
    val visibleProfile = (authState as? LastFmAuthState.Verification)?.data?.profile ?: storedProfile
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var openedToken by rememberSaveable { mutableStateOf<String?>(null) }
    var leftForBrowser by rememberSaveable { mutableStateOf(false) }
    val awaitingToken = (authState as? LastFmAuthState.AwaitingApproval)?.request?.token

    LaunchedEffect(visibleProfile.avatarUrl) {
        paletteViewModel.setAvatarUrl(visibleProfile.avatarUrl)
    }
    LaunchedEffect(viewModel) {
        viewModel.messageFlow.collect { snackbarHostState.showSnackbar(it) }
    }
    LaunchedEffect(awaitingToken) {
        val state = authState as? LastFmAuthState.AwaitingApproval ?: return@LaunchedEffect
        if (state.request.token != openedToken) {
            openedToken = state.request.token
            openUrl(context, state.request.authorizeUrl)
        }
    }
    LaunchedEffect(authState) {
        if (authState is LastFmAuthState.Connected) {
            viewModel.consumeConnected()
            onConnected()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        leftForBrowser = authState is LastFmAuthState.AwaitingApproval
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (leftForBrowser && authState is LastFmAuthState.AwaitingApproval) viewModel.completeAuth(automatic = true)
        leftForBrowser = false
    }

    LastFmConnectContent(
        authState = authState,
        storedProfile = storedProfile,
        seedColor = seedColor,
        isRefreshing = isRefreshing,
        snackbarHostState = snackbarHostState,
        actions = LastFmConnectActions(
            onBack = {
                viewModel.cancelConnection()
                onCancelled()
            },
            onRequestAuth = viewModel::requestAuth,
            onCompleteAuth = { viewModel.completeAuth() },
            onReopenAuthorize = { url -> openUrl(context, url) },
            onConfirm = viewModel::confirmConnection,
            onNotMe = viewModel::startOver,
            onCancelFlow = viewModel::startOver,
            onRefresh = viewModel::refreshProfile,
            onOpenProfile = { username -> profileUrl(username)?.let { openUrl(context, it) } },
            onSignOut = viewModel::signOut,
        ),
        modifier = modifier,
    )
}

internal class LastFmConnectActions(
    val onBack: () -> Unit,
    val onRequestAuth: () -> Unit,
    val onCompleteAuth: () -> Unit,
    val onReopenAuthorize: (String) -> Unit,
    val onConfirm: () -> Unit,
    val onNotMe: () -> Unit,
    val onCancelFlow: () -> Unit,
    val onRefresh: () -> Unit,
    val onOpenProfile: (String) -> Unit,
    val onSignOut: () -> Unit,
)

private data class FlowScreen(val stage: LastFmStage, val auth: LastFmAuthState)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LastFmConnectContent(
    authState: LastFmAuthState,
    storedProfile: ProfileUiState,
    seedColor: Long?,
    isRefreshing: Boolean,
    snackbarHostState: SnackbarHostState,
    actions: LastFmConnectActions,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val stage = when {
        storedProfile.isLoggedIn && authState !is LastFmAuthState.Verification -> LastFmStage.ACCOUNT
        authState is LastFmAuthState.Requesting -> LastFmStage.OPENING
        authState is LastFmAuthState.AwaitingApproval -> LastFmStage.APPROVE
        authState is LastFmAuthState.Verification || authState is LastFmAuthState.Connected -> LastFmStage.VERIFY
        authState is LastFmAuthState.Error -> LastFmStage.ERROR
        else -> LastFmStage.CONNECT
    }
    val heroProfile = (authState as? LastFmAuthState.Verification)?.data?.profile ?: storedProfile
    val checking = (authState as? LastFmAuthState.AwaitingApproval)?.isChecking == true
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    var lastVerification by remember { mutableStateOf<LastFmAuthState.Verification?>(null) }
    if (authState is LastFmAuthState.Verification) lastVerification = authState
    // While the screen closes after confirming, keep showing the confirmed account instead of a blank step.
    val shownAuth = if (authState is LastFmAuthState.Connected) {
        lastVerification?.copy(isConfirming = true) ?: authState
    } else {
        authState
    }
    var previousStage by remember { mutableStateOf(stage) }
    LaunchedEffect(stage) {
        if (stage == LastFmStage.VERIFY && previousStage != LastFmStage.VERIFY) haptic.successPulse()
        previousStage = stage
    }

    val profileColors = seedColor?.let { ThemePresets.schemeFromSeed(it, dark = isSystemInDarkTheme()) }
        ?: MaterialTheme.colorScheme
    MaterialTheme(colorScheme = profileColors, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
        val pullState = rememberPullToRefreshState()
        Scaffold(
            modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = MaterialTheme.colorScheme.surface,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { Text(if (stage == LastFmStage.ACCOUNT) "Your Last.fm" else "Last.fm") },
                    navigationIcon = {
                        IconButton(onClick = actions.onBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (stage == LastFmStage.ACCOUNT) {
                            IconButton(
                                onClick = actions.onRefresh,
                                enabled = !isRefreshing,
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                if (isRefreshing) {
                                    LoadingIndicator(modifier = Modifier.size(24.dp))
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh profile")
                                }
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .pullToRefresh(
                        isRefreshing = isRefreshing,
                        state = pullState,
                        enabled = stage == LastFmStage.ACCOUNT,
                        onRefresh = {
                            haptic.pullRefreshRelease()
                            actions.onRefresh()
                        },
                    ),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    LastFmHero(stage = stage, avatarUrl = heroProfile.avatarUrl, busy = checking)
                    AnimatedContent(
                        targetState = FlowScreen(stage, shownAuth),
                        contentKey = { it.stage },
                        transitionSpec = {
                            val forward = targetState.stage.ordinal >= initialState.stage.ordinal
                            val direction = if (forward) 1 else -1
                            (
                                slideInHorizontally(motion.spatial()) { it / SLIDE_DIVISOR * direction } +
                                    fadeIn(motion.effects())
                                ) togetherWith (
                                slideOutHorizontally(motion.spatial()) { -it / SLIDE_DIVISOR * direction } +
                                    fadeOut(motion.fastEffects())
                                ) using SizeTransform(clip = false)
                        },
                        modifier = Modifier.widthIn(max = MAX_CONTENT_WIDTH).fillMaxWidth(),
                        label = "lastFmStage",
                    ) { screen ->
                        when (screen.stage) {
                            LastFmStage.CONNECT -> ConnectContent(actions.onRequestAuth)
                            LastFmStage.OPENING -> OpeningContent(actions.onCancelFlow)
                            LastFmStage.APPROVE -> (screen.auth as? LastFmAuthState.AwaitingApproval)?.let {
                                ApproveContent(it, actions)
                            }
                            LastFmStage.VERIFY -> (screen.auth as? LastFmAuthState.Verification)?.let {
                                LastFmVerifyContent(state = it, onConfirm = actions.onConfirm, onNotMe = actions.onNotMe)
                            }
                            LastFmStage.ERROR -> ErrorContent(
                                message = (screen.auth as? LastFmAuthState.Error)?.message.orEmpty(),
                                onRetry = actions.onRequestAuth,
                                onCancel = actions.onBack,
                            )
                            LastFmStage.ACCOUNT -> LastFmAccountContent(
                                profile = storedProfile,
                                onOpenProfile = { actions.onOpenProfile(storedProfile.username) },
                                onLogout = { confirmLogout = true },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = isRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }

        if (confirmLogout) {
            AlertDialog(
                onDismissRequest = { confirmLogout = false },
                icon = { Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null) },
                title = { Text("Log out of Last.fm?") },
                text = {
                    Text(
                        "Scrobbling stops and Made for you, Top artists and genres go back to this device's plays. " +
                            "Your history stays safe on Last.fm.",
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmLogout = false
                            actions.onSignOut()
                        },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Log out") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmLogout = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectContent(onConnect: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        StageHeadline(
            title = "Connect Last.fm",
            body = "Scrobble what you play and let your listening history shape Inami.",
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Benefit(
                    icon = Icons.Rounded.GraphicEq,
                    title = "Every play, scrobbled",
                    body = "Local, streamed and offline plays. Offline ones send when you're back online.",
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Benefit(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "A home that knows you",
                    body = "Your scrobbles mix with this device's plays in Made for you, Top artists and genres.",
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Benefit(
                    icon = Icons.Rounded.Favorite,
                    title = "Loves and stats",
                    body = "Love tracks from the player and keep your Last.fm stats one tap away.",
                    container = MaterialTheme.colorScheme.tertiaryContainer,
                    content = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
        ProminentButton(
            text = "Continue to Last.fm",
            icon = Icons.AutoMirrored.Rounded.OpenInNew,
            loading = false,
            onClick = onConnect,
        )
        Text(
            text = "You approve access on last.fm. Inami never sees your password.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun OpeningContent(onCancel: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        StageHeadline(title = "Opening Last.fm…", body = "Getting a secure sign-in link.")
        TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ApproveContent(state: LastFmAuthState.AwaitingApproval, actions: LastFmConnectActions) {
    val motion = InamiMotion.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        LastFmSteps(current = 1)
        StageHeadline(
            title = "Approve in your browser",
            body = "On last.fm, tap “Yes, allow access”, then come back. Inami checks for you as soon as you return.",
        )
        AnimatedVisibility(
            visible = state.notApprovedYet,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            InlineNotice(
                text = "Last.fm hasn't received your approval yet. Allow access in the browser, then check again.",
                error = false,
            )
        }
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ProminentButton(
                text = if (state.isChecking) "Checking…" else "I've approved access",
                icon = Icons.Rounded.Check,
                loading = state.isChecking,
                onClick = actions.onCompleteAuth,
            )
            OutlinedButton(
                onClick = { actions.onReopenAuthorize(state.request.authorizeUrl) },
                enabled = !state.isChecking,
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight),
                shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight),
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text("Reopen Last.fm", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
            TextButton(
                onClick = actions.onCancelFlow,
                enabled = !state.isChecking,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) { Text("Start over") }
        }
    }
}

@Composable
private fun ErrorContent(message: String, onRetry: () -> Unit, onCancel: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        StageHeadline(title = "Couldn't connect", body = message.ifBlank { "Something went wrong talking to Last.fm." })
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ProminentButton(text = "Try again", icon = Icons.Rounded.Refresh, loading = false, onClick = onRetry)
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                Text("Not now")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StageHeadline(title: String, body: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLargeEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Benefit(icon: ImageVector, title: String, body: String, container: Color, content: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
        Surface(shape = CircleShape, color = container, contentColor = content, modifier = Modifier.size(44.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun profileUrl(username: String): String? {
    val name = username.trim().takeIf(String::isNotEmpty) ?: return null
    return "https://www.last.fm/user/" + URLEncoder.encode(name, Charsets.UTF_8.name()).replace("+", "%20")
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private const val SLIDE_DIVISOR = 6
private val MAX_CONTENT_WIDTH = 640.dp

private val PreviewActions = LastFmConnectActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {})

@Preview(showBackground = true)
@Composable
private fun LastFmConnectPreview() {
    InamiTheme(darkTheme = false) {
        LastFmConnectContent(
            authState = LastFmAuthState.Idle,
            storedProfile = ProfileUiState(),
            seedColor = null,
            isRefreshing = false,
            snackbarHostState = remember { SnackbarHostState() },
            actions = PreviewActions,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LastFmApprovePreview() {
    InamiTheme(darkTheme = true) {
        LastFmConnectContent(
            authState = LastFmAuthState.AwaitingApproval(AuthRequest("token", "https://last.fm"), notApprovedYet = true),
            storedProfile = ProfileUiState(),
            seedColor = null,
            isRefreshing = false,
            snackbarHostState = remember { SnackbarHostState() },
            actions = PreviewActions,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LastFmVerifyPreview() {
    InamiTheme(darkTheme = false) {
        LastFmConnectContent(
            authState = LastFmAuthState.Verification(LastFmVerification(PreviewProfile)),
            storedProfile = ProfileUiState(),
            seedColor = null,
            isRefreshing = false,
            snackbarHostState = remember { SnackbarHostState() },
            actions = PreviewActions,
        )
    }
}

@Preview(showBackground = true, heightDp = 1600)
@Composable
private fun LastFmAccountPreview() {
    InamiTheme(darkTheme = true) {
        LastFmConnectContent(
            authState = LastFmAuthState.Idle,
            storedProfile = PreviewProfile,
            seedColor = null,
            isRefreshing = false,
            snackbarHostState = remember { SnackbarHostState() },
            actions = PreviewActions,
        )
    }
}

private val PreviewProfile = ProfileUiState(
    username = "tanos",
    realName = "Tanos",
    scrobblesToday = 42,
    totalScrobbles = 128_433,
    artistCount = 1_204,
    albumCount = 2_310,
    trackCount = 9_877,
    recentTracks = listOf(
        LastFmRecentTrack("Midnight City", "M83", "Hurry Up, We're Dreaming", isNowPlaying = true),
        LastFmRecentTrack("Genesis", "Grimes", "Visions", playedAtEpochSec = 1_760_000_000L),
    ),
    topArtists = listOf(LastFmArtistPlayCount("M83", 1_820), LastFmArtistPlayCount("Grimes", 1_204)),
    lastUpdatedEpochMillis = 1_760_000_000_000L,
    isLoggedIn = true,
)
