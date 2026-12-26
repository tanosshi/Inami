package com.tanos.inami.feature.streaming.recognition

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.recognition.RecognitionProblem
import com.tanos.inami.data.recognition.RecognizedSong
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song

private const val MICROPHONE = Manifest.permission.RECORD_AUDIO
private val FlatRing: (Float) -> Float = { 0f }

/** Consent, the microphone permission and the sheet that listens and shows the song, one after the other. */
@Composable
internal fun SongRecognition(
    viewModel: SongRecognitionViewModel,
    onPlayLocal: (Song) -> Unit,
    onPlayOnline: (RemoteTrack) -> Unit,
    onSearch: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val haptic = LocalHapticController.current
    // Android stops showing its own question after it was declined twice; from then on only the app's settings help.
    var onlySettingsHelp by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            viewModel.listen()
        } else {
            onlySettingsHelp = activity?.shouldShowRequestPermissionRationale(MICROPHONE) == false
            viewModel.onMicrophoneDenied()
        }
    }

    LaunchedEffect(state) {
        when (state) {
            RecognitionUiState.NeedsMicrophone -> if (context.canUseMicrophone()) viewModel.listen() else permission.launch(MICROPHONE)
            is RecognitionUiState.Failed -> haptic.elasticBounce()
            else -> Unit
        }
    }
    val found = (state as? RecognitionUiState.Found)?.song
    LaunchedEffect(found) { if (found != null) haptic.successPulse() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (viewModel.state.value == RecognitionUiState.MicrophoneDenied && context.canUseMicrophone()) viewModel.listen()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (activity?.isChangingConfigurations != true) viewModel.onScreenLeft()
    }

    when (state) {
        RecognitionUiState.Closed, RecognitionUiState.NeedsMicrophone -> Unit
        RecognitionUiState.AskConsent -> RecognitionConsentDialog(
            agreeLabel = "Agree and listen",
            onAgree = viewModel::agree,
            onDismiss = viewModel::close,
        )
        else -> RecognitionSheet(
            state = state,
            viewModel = viewModel,
            onlySettingsHelp = onlySettingsHelp,
            onOpenAppSettings = { context.openAppSettings() },
            onPlayLocal = { song -> viewModel.play { onPlayLocal(song) } },
            onPlayOnline = { track -> viewModel.play { onPlayOnline(track) } },
            onSearch = { viewModel.close(); onSearch(it) },
        )
    }
}

private fun Context.canUseMicrophone(): Boolean =
    ContextCompat.checkSelfPermission(this, MICROPHONE) == PackageManager.PERMISSION_GRANTED

private fun Context.openAppSettings() {
    runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecognitionSheet(
    state: RecognitionUiState,
    viewModel: SongRecognitionViewModel,
    onlySettingsHelp: Boolean,
    onOpenAppSettings: () -> Unit,
    onPlayLocal: (Song) -> Unit,
    onPlayOnline: (RemoteTrack) -> Unit,
    onSearch: (String) -> Unit,
) {
    val motion = InamiMotion.current
    ModalBottomSheet(
        onDismissRequest = viewModel::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        AnimatedContent(
            targetState = state,
            contentKey = { if (it == RecognitionUiState.Checking) RecognitionUiState.Listening::class else it::class },
            transitionSpec = {
                fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) using
                    SizeTransform(clip = false) { _, _ -> motion.spatial() }
            },
            contentAlignment = Alignment.TopCenter,
            label = "recognition",
        ) { shown ->
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (shown) {
                    is RecognitionUiState.Found -> FoundContent(shown, onPlayLocal, onPlayOnline, onSearch, viewModel::listen)
                    is RecognitionUiState.Failed -> ProblemContent(shown.problem, viewModel::retry)
                    RecognitionUiState.MicrophoneDenied -> InamiEmptyState(
                        message = "Inami can't hear the music",
                        icon = Icons.Rounded.MicOff,
                        hint = if (onlySettingsHelp) {
                            "Allow the microphone under Permissions in Inami's app settings, then come back."
                        } else {
                            "It needs the microphone to identify a song, and uses it for nothing else."
                        },
                        actionLabel = if (onlySettingsHelp) "Open app settings" else "Allow microphone",
                        onAction = if (onlySettingsHelp) onOpenAppSettings else viewModel::askForMicrophone,
                        compact = true,
                    )
                    else -> ListeningContent(shown == RecognitionUiState.Checking, viewModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnScope.ListeningContent(checking: Boolean, viewModel: SongRecognitionViewModel) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val level by viewModel.level.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    // The badge grows with the music, which shows at a glance that the phone hears it.
    val loudness = animateFloatAsState(if (checking || !motion.decorative) 0f else level, motion.spatial(), label = "loudness")
    val ring = animateFloatAsState(if (checking) 1f else progress, motion.slowEffects(), label = "listening time")
    val amplitude: (Float) -> Float = if (motion.decorative) WavyProgressIndicatorDefaults.indicatorAmplitude else FlatRing

    Box(Modifier.padding(vertical = 16.dp).size(208.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(
            progress = { ring.value.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxSize(),
            amplitude = amplitude,
        )
        MorphingShapeBadge(
            from = MaterialShapes.Cookie9Sided,
            to = MaterialShapes.Circle,
            morphed = checking,
            color = colors.primaryContainer,
            modifier = Modifier.size(128.dp).graphicsLayer {
                val scale = 0.9f + loudness.value * 0.25f
                scaleX = scale
                scaleY = scale
            },
        ) {
            if (checking) {
                LoadingIndicator(color = colors.onPrimaryContainer)
            } else {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(48.dp))
            }
        }
    }
    Column(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            if (checking) "Looking it up" else "Listening",
            style = MaterialTheme.typography.headlineMediumEmphasized,
            textAlign = TextAlign.Center,
        )
        Text(
            if (checking) "Done listening, waiting for Shazam" else "Hold your phone near the music",
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    TextButton(
        onClick = { haptic.quickClick(); viewModel.close() },
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.padding(top = 16.dp),
    ) { Text("Cancel") }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnScope.FoundContent(
    found: RecognitionUiState.Found,
    onPlayLocal: (Song) -> Unit,
    onPlayOnline: (RemoteTrack) -> Unit,
    onSearch: (String) -> Unit,
    onListenAgain: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    val song = found.song
    val playable = found.playable
    ArtworkImage(
        model = song.artworkUrl,
        contentDescription = null,
        shape = InamiArtworkShapes.hero,
        requestSizePx = 400,
        modifier = Modifier.padding(top = 8.dp, bottom = 20.dp).size(200.dp),
    )
    Column(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            song.title,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
        if (song.artist.isNotEmpty()) {
            Text(song.artist, style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        val place = when (playable) {
            is Playable.InLibrary -> "In your library"
            else -> song.album
        }
        if (place != null) {
            Text(
                place,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    found.playError?.let { reason ->
        Text(
            reason,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Assertive },
        )
    }

    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = {
            if (found.starting) return@Button
            haptic.quickClick()
            when (playable) {
                is Playable.InLibrary -> onPlayLocal(playable.song)
                is Playable.Online -> onPlayOnline(playable.track)
                Playable.Nowhere -> onSearch(song.searchText)
                Playable.Looking -> Unit
            }
        },
        enabled = playable != Playable.Looking,
        shapes = buttonShapesFor(height),
        contentPadding = ButtonDefaults.contentPaddingFor(height),
        modifier = Modifier.padding(top = 24.dp).fillMaxWidth().heightIn(min = height),
    ) {
        when {
            found.starting -> {
                LoadingIndicator(color = LocalContentColor.current, modifier = Modifier.size(32.dp))
                Text(
                    "Loading song",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.padding(start = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            playable == Playable.Looking -> LoadingIndicator(
                color = LocalContentColor.current,
                modifier = Modifier.size(32.dp).semantics { contentDescription = "Looking for a way to play it" },
            )
            else -> Text(
                when {
                    playable == Playable.Nowhere -> "Search for it"
                    found.playError != null -> "Try again"
                    else -> "Play"
                },
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
        }
    }
    Row(Modifier.padding(top = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (playable != Playable.Nowhere) {
            FilledTonalButton(
                onClick = { haptic.quickClick(); onSearch(song.searchText) },
                enabled = !found.starting,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text("Search", textAlign = TextAlign.Center) }
        }
        FilledTonalButton(
            onClick = { haptic.quickClick(); onListenAgain() },
            enabled = !found.starting,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) { Text("Listen again", textAlign = TextAlign.Center) }
    }
    song.pageUrl?.let { page ->
        TextButton(
            onClick = { haptic.quickClick(); runCatching { uriHandler.openUri(page) } },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.padding(top = 4.dp),
        ) { Text("Found by Shazam") }
    }
}

@Composable
private fun ProblemContent(problem: RecognitionProblem, onRetry: () -> Unit) {
    val text = when (problem) {
        RecognitionProblem.NO_MATCH ->
            ProblemText(Icons.Rounded.MusicOff, "No match", "Try a clearer part of the song. Live versions and quiet songs in noisy places are hard.", "Listen again")
        RecognitionProblem.TOO_QUIET ->
            ProblemText(Icons.Rounded.VolumeDown, "Too quiet to hear", "Move closer to the music or turn it up. Nothing was sent.", "Listen again")
        RecognitionProblem.MICROPHONE_MUTED ->
            ProblemText(Icons.Rounded.MicOff, "The microphone is muted", "Turn on microphone access in Android's quick settings, or end your call. Nothing was sent.", "Listen again")
        RecognitionProblem.MICROPHONE_UNAVAILABLE ->
            ProblemText(Icons.Rounded.MicOff, "The microphone didn't start", "Another app may be using it. Nothing was sent.", "Listen again")
        RecognitionProblem.OFFLINE ->
            ProblemText(Icons.Rounded.CloudOff, "Couldn't reach Shazam", "Check your connection and offline mode. What Inami heard is ready to send again while this stays open.", "Send again")
        RecognitionProblem.TOO_MANY_REQUESTS ->
            ProblemText(Icons.Rounded.HourglassTop, "Shazam needs a break", "It got too many questions in a short time. Wait a minute; what Inami heard is ready to send again.", "Send again")
        RecognitionProblem.SERVICE_FAILED ->
            ProblemText(Icons.Rounded.CloudOff, "Shazam didn't answer properly", "It may be down, or may have changed how it works.", "Try again")
    }
    InamiEmptyState(
        message = text.message,
        icon = text.icon,
        hint = text.hint,
        actionLabel = text.action,
        onAction = onRetry,
        compact = true,
    )
}

private class ProblemText(val icon: ImageVector, val message: String, val hint: String, val action: String)
