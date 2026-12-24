package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.lyrics.overlay.OverlayPermission
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.activeTranslationProviders

@Composable
fun FloatingLyricsCustomizerRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val permitted = rememberOverlayPermitted()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    var undoSnapshot by remember { mutableStateOf<FloatingLyricsSettings?>(null) }
    FloatingLyricsCustomizerScreen(
        settings = settings.floatingLyrics,
        permitted = permitted,
        canTranslate = settings.activeTranslationProviders().isNotEmpty(),
        canUndo = undoSnapshot != null,
        onAllow = { permissionLauncher.launch(OverlayPermission.overlaySettingsIntent(context)) },
        onUndo = {
            undoSnapshot?.let { snapshot -> viewModel.updateFloatingLyrics { snapshot } }
            undoSnapshot = null
        },
        onChange = { transform ->
            undoSnapshot = settings.floatingLyrics
            viewModel.updateFloatingLyrics(transform)
        },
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
