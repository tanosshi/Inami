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
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmWarmupState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.profile.component.LastFmHero
import com.tanos.inami.feature.profile.component.LastFmStage
import com.tanos.inami.feature.profile.viewmodel.LastFmAuthState
import com.tanos.inami.feature.profile.viewmodel.LastFmConnectViewModel
import com.tanos.inami.feature.shell.R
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
    val scrobblesOnly by viewModel.lastFmScrobblesOnly.collectAsStateWithLifecycle()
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
                scrobblesOnly = scrobblesOnly,
                settings = settings,
                viewModel = viewModel,
                onSignOut = lastFm::signOut,
            )
        } else {
            ConnectContent(
                authState = authState,
                scrobblesOnly = scrobblesOnly,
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
    scrobblesOnly: Boolean,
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
        title = stringResource(R.string.setup_log_in_to_last_fm),
        subtitle = stringResource(R.string.setup_optional_and_you_can_do_it_later),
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
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = cardShapes.extraLarge) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SetupFeatureLine(Icons.Rounded.Podcasts, stringResource(R.string.shell_scrobbling), stringResource(R.string.setup_every_song_you_finish_is_saved_to))
                if (scrobblesOnly) {
                    SetupFeatureLine(Icons.Rounded.Key, stringResource(R.string.setup_stats_loves_and_history), stringResource(R.string.setup_need_an_api_key_with_last_fm_pro))
                } else {
                    SetupFeatureLine(Icons.Rounded.Shuffle, stringResource(R.string.setup_personal_picks), stringResource(R.string.setup_smart_shuffle_and_home_learn_what_you))
                    SetupFeatureLine(Icons.Rounded.History, stringResource(R.string.setup_your_history), stringResource(R.string.setup_on_this_day_stats_and_rediscover_from))
                    SetupFeatureLine(Icons.Rounded.Favorite, stringResource(R.string.setup_loved_tracks), stringResource(R.string.setup_likes_stay_in_sync_both_ways))
                }
            }
        }
        when (authState) {
            is LastFmAuthState.AwaitingApproval -> {
                SetupNote(
                    icon = Icons.Rounded.Schedule,
                    text = if (authState.notApprovedYet) {
                        stringResource(R.string.setup_last_fm_hasnt_seen_your_approval_yet)
                    } else {
                        stringResource(R.string.setup_allow_inami_in_the_browser_that_just)
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
                    OutlinedButton(onClick = onReopen, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.setup_open_again)) }
                    Button(onClick = onCheck, enabled = !authState.isChecking, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.setup_i_approved_it)) }
                }
            }
            is LastFmAuthState.Verification -> SetupNote(Icons.Rounded.Person, stringResource(R.string.setup_signing_in_as, authState.data.profile.username))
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
                        title = if (authState is LastFmAuthState.Error) stringResource(R.string.shell_try_again) else stringResource(R.string.setup_log_in_with_last_fm),
                        description = stringResource(R.string.setup_opens_last_fm_in_your_browser_to),
                        enabled = authState !is LastFmAuthState.Requesting,
                        onClick = onConnect,
                    )
                    SetupChoiceCard(
                        corners = OuterCorners.stacked(1, 2),
                        selected = false,
                        radio = true,
                        icon = Icons.Rounded.WifiOff,
                        title = stringResource(R.string.shell_not_now),
                        description = stringResource(R.string.setup_inami_works_fully_without_an_account),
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
    scrobblesOnly: Boolean,
    settings: AppSettings,
    viewModel: SetupViewModel,
    onSignOut: () -> Unit,
) {
    val warmup by viewModel.lastFmWarmupState.collectAsStateWithLifecycle()
    val history by viewModel.lastFmHistoryState.collectAsStateWithLifecycle()
    SetupPageLayout(
        page = SetupPage.LAST_FM,
        title = stringResource(R.string.setup_hi, username),
        subtitle = stringResource(R.string.setup_your_library_is_ready_were_almost_done),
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
                        contentDescription = stringResource(R.string.setup_s_profile_picture, username),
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
        if (scrobblesOnly) {
            SetupNote(Icons.Rounded.Key, stringResource(R.string.setup_your_plays_are_sent_from_now_on))
        } else {
            BackgroundDataCard(warmup, history) { action ->
                when (action) {
                    HistoryAction.PAUSE -> viewModel.pauseLastFmHistory(username)
                    HistoryAction.RESUME -> viewModel.resumeLastFmHistory(username)
                    HistoryAction.START -> viewModel.startLastFmHistory(username)
                }
            }
        }
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 1,
                icon = Icons.Rounded.Podcasts,
                title = stringResource(R.string.setup_scrobble_what_i_play),
                description = stringResource(R.string.setup_send_what_you_play_to_your_profile),
                checked = settings.scrobblingEnabled,
                onCheckedChange = { enabled -> viewModel.setScrobbling(enabled) },
            )
        }
        TextButton(onClick = onSignOut, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.setup_use_a_different_account)) }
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
        is LastFmWarmupState.Running -> DataStatus(stringResource(R.string.setup_getting_your_profile_ready_of, warmup.completed, warmup.total), null)
        is LastFmWarmupState.Done -> DataStatus(stringResource(R.string.setup_profile_top_artists_and_loved_tracks_are), Icons.Rounded.CheckCircle)
        is LastFmWarmupState.Failed -> DataStatus(stringResource(R.string.setup_your_profile_will_finish_loading_later), Icons.Rounded.Schedule)
        LastFmWarmupState.Idle -> DataStatus(stringResource(R.string.setup_getting_your_profile_ready), null)
    }
    val scrobbles = when (history) {
        is LastFmHistoryImportState.Downloading -> DataStatus(
            text = buildString {
                append(stringResource(R.string.setup_downloading_scrobbles, formatter.format(history.downloaded)))
                history.expectedTotal?.let { append(" of ${formatter.format(it)}") }
            },
            icon = null,
            action = HistoryAction.PAUSE,
            progress = history.expectedTotal?.takeIf { it > 0 }?.let { (history.downloaded.toFloat() / it).coerceIn(0f, 1f) },
        )
        is LastFmHistoryImportState.Building ->
            DataStatus(stringResource(R.string.setup_organising_scrobbles, formatter.format(history.downloaded)), null, HistoryAction.PAUSE)
        is LastFmHistoryImportState.Preparing -> DataStatus(stringResource(R.string.setup_preparing_your_scrobble_history), null, HistoryAction.PAUSE)
        is LastFmHistoryImportState.Retrying -> DataStatus(stringResource(R.string.setup_retrying_the_scrobble_download), null, HistoryAction.PAUSE)
        is LastFmHistoryImportState.WaitingForNetwork ->
            DataStatus(stringResource(R.string.setup_scrobble_history_downloads_once_youre_on), Icons.Rounded.WifiOff, HistoryAction.PAUSE)
        is LastFmHistoryImportState.Paused -> DataStatus(
            text = stringResource(R.string.setup_scrobble_download_paused_saved, formatter.format(history.downloaded)),
            icon = Icons.Rounded.PauseCircle,
            action = HistoryAction.RESUME,
            progress = history.expectedTotal?.takeIf { it > 0 }?.let { (history.downloaded.toFloat() / it).coerceIn(0f, 1f) },
        )
        is LastFmHistoryImportState.Completed -> DataStatus(stringResource(R.string.setup_scrobbles_saved, formatter.format(history.downloaded)), Icons.Rounded.CheckCircle)
        is LastFmHistoryImportState.Partial -> DataStatus(stringResource(R.string.setup_most_of_your_scrobbles_are_saved), Icons.Rounded.CheckCircle)
        is LastFmHistoryImportState.Failed -> DataStatus(
            text = stringResource(R.string.setup_the_scrobble_download_stopped),
            icon = Icons.Rounded.ErrorOutline,
            action = if (history.canResume) HistoryAction.RESUME else HistoryAction.START,
        )
        LastFmHistoryImportState.NotDownloaded -> DataStatus(stringResource(R.string.setup_your_scrobble_history_isnt_downloaded_yet), Icons.Rounded.History, HistoryAction.START)
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = cardShapes.extraLarge) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DataLine(profile)
            DataLine(scrobbles, onAction = onHistoryAction)
            Text(
                stringResource(R.string.setup_no_need_to_wait_here_your_scrobbles),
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
                LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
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
