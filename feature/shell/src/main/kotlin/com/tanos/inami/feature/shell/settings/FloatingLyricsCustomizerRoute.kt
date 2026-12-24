package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tanos.inami.feature.lyrics.overlay.OverlayPermission
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.LyricsSample
import com.tanos.inami.model.activeTranslationProviders

@Composable
fun FloatingLyricsCustomizerRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: SettingsViewModel = hiltViewModel(),
    demoViewModel: FloatingLyricsDemoViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val permitted = rememberOverlayPermitted()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    var undoSnapshot by remember { mutableStateOf<FloatingLyricsSettings?>(null) }
    // Sliders move the floating lyrics through the draft and are stored once, when the finger lifts.
    var draft by remember { mutableStateOf<FloatingLyricsSettings?>(null) }
    LaunchedEffect(settings.floatingLyrics) { draft = null }
    var sample by remember { mutableStateOf<LyricsSample?>(null) }

    fun change(transform: (FloatingLyricsSettings) -> FloatingLyricsSettings) {
        undoSnapshot = settings.floatingLyrics
        draft = draft?.let(transform)
        viewModel.updateFloatingLyrics(transform)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(permitted, lifecycle, demoViewModel) {
        if (!permitted) return@LaunchedEffect
        val picked = sample ?: demoViewModel.pickSample().also { sample = it }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            demoViewModel.play(
                sample = picked,
                look = snapshotFlow { draft ?: settings.floatingLyrics },
                onMoved = { moved ->
                    change { it.copy(layout = it.layout.copy(side = moved.side, verticalPermille = moved.verticalPermille)) }
                },
            )
        }
    }

    FloatingLyricsCustomizerScreen(
        settings = draft ?: settings.floatingLyrics,
        sample = sample.takeIf { permitted },
        permitted = permitted,
        canTranslate = settings.activeTranslationProviders().isNotEmpty(),
        canUndo = undoSnapshot != null,
        onAllow = { permissionLauncher.launch(OverlayPermission.overlaySettingsIntent(context)) },
        onUndo = {
            undoSnapshot?.let { snapshot -> viewModel.updateFloatingLyrics { snapshot } }
            undoSnapshot = null
        },
        onDraft = { transform -> draft = transform(draft ?: settings.floatingLyrics) },
        onChange = ::change,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

/** Read again on every return to the app, because the permission is only ever changed in system settings. */
@Composable
internal fun rememberOverlayPermitted(): Boolean {
    val context = LocalContext.current
    var permitted by remember { mutableStateOf(OverlayPermission.canDrawOverlays(context)) }
    LifecycleResumeEffect(context) {
        permitted = OverlayPermission.canDrawOverlays(context)
        onPauseOrDispose {}
    }
    return permitted
}
