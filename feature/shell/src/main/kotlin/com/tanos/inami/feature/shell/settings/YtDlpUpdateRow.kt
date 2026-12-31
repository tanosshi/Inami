package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.feature.shell.R
import com.tanos.inami.network.YtDlpUpdatePhase
import com.tanos.inami.network.YtDlpUpdateState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.YtDlpAutoUpdate
import com.tanos.inami.network.YtDlpUpdater
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Optional
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
internal class YtDlpUpdateViewModel @Inject constructor(
    updater: Optional<YtDlpUpdater>,
    private val settings: SettingsRepository,
    /** An update keeps going when the user leaves Settings; it is short and must not stop half way. */
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val updater = updater.getOrNull()

    val available: Boolean = this.updater != null

    val state: StateFlow<YtDlpUpdateState> = this.updater?.state ?: MutableStateFlow(YtDlpUpdateState())

    fun check() {
        val updater = updater ?: return
        if (state.value.phase.busy) return
        appScope.launch { updater.check() }
    }

    fun update() {
        val updater = updater ?: return
        if (state.value.phase.busy) return
        appScope.launch { updater.update() }
    }

    fun chooseAutoUpdate(mode: YtDlpAutoUpdate) {
        appScope.launch { settings.setYtDlpAutoUpdate(mode) }
    }

    fun restoreBundled() {
        val updater = updater ?: return
        if (state.value.phase.busy) return
        appScope.launch { updater.restoreBundled() }
    }
}

private const val TITLE = "YouTube toolkit"

private val YtDlpUpdatePhase.busy: Boolean
    get() = this == YtDlpUpdatePhase.CHECKING || this == YtDlpUpdatePhase.DOWNLOADING ||
        this == YtDlpUpdatePhase.VERIFYING || this == YtDlpUpdatePhase.INSTALLING ||
        this == YtDlpUpdatePhase.TESTING

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun YtDlpUpdateRow(viewModel: YtDlpUpdateViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    // One automatic look per app run; GitHub allows few unauthenticated requests an hour.
    LaunchedEffect(viewModel) { if (state.latestVersion == null && state.phase == YtDlpUpdatePhase.IDLE) viewModel.check() }
    LaunchedEffect(state.phase) {
        when (state.phase) {
            YtDlpUpdatePhase.DONE -> haptic.successPulse()
            YtDlpUpdatePhase.FAILED -> haptic.elasticBounce()
            else -> Unit
        }
    }
    val busy = state.phase.busy
    RevealColumn(spacing = 8.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().then(searchTargetModifier(TITLE)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsRowIcon(title = TITLE)
            Column(Modifier.weight(1f)) {
                Text(TITLE, style = MaterialTheme.typography.bodyLarge)
                AnimatedContent(
                    targetState = state.subtitle(viewModel.available),
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    label = "ytDlpSubtitle",
                ) { subtitle ->
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.phase == YtDlpUpdatePhase.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            if (viewModel.available) {
                if (state.updateAvailable) {
                    FilledTonalButton(
                        onClick = { haptic.quickClick(); viewModel.update() },
                        enabled = !busy,
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(R.string.settings_update_2)) }
                } else {
                    TextButton(
                        onClick = { haptic.quickClick(); viewModel.check() },
                        enabled = !busy,
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(R.string.settings_check)) }
                }
            }
        }
        AnimatedVisibility(
            visible = busy,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            val target = state.progress
            val indicatorModifier = Modifier.fillMaxWidth().padding(start = 56.dp)
            if (state.phase == YtDlpUpdatePhase.DOWNLOADING && target != null) {
                val progress by animateFloatAsState(target, motion.slowSpatial(), label = "ytDlpProgress")
                LinearWavyProgressIndicator(progress = { progress }, modifier = indicatorModifier)
            } else {
                LinearWavyProgressIndicator(modifier = indicatorModifier)
            }
        }
        AnimatedVisibility(
            visible = state.userInstalled && !busy && state.bundledVersion != null,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            TextButton(
                onClick = { haptic.quickClick(); viewModel.restoreBundled() },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.padding(start = 44.dp),
            ) { Text("Use the version shipped with the app (${state.bundledVersion})") }
        }
    }
}

@Composable
internal fun YtDlpAutoUpdateRow(mode: YtDlpAutoUpdate, viewModel: YtDlpUpdateViewModel = hiltViewModel()) {
    if (!viewModel.available) return
    ChoiceRow(
        title = stringResource(R.string.settings_auto_update),
        subtitle = stringResource(
            when (mode) {
                YtDlpAutoUpdate.OFF -> R.string.settings_auto_update_off
                YtDlpAutoUpdate.AFTER_FAILURES -> R.string.settings_auto_update_failures
                YtDlpAutoUpdate.DAILY -> R.string.settings_auto_update_daily
                YtDlpAutoUpdate.WEEKLY -> R.string.settings_auto_update_weekly
            },
        ),
        options = YtDlpAutoUpdate.entries,
        selected = mode,
        label = {
            when (it) {
                YtDlpAutoUpdate.OFF -> "Off"
                YtDlpAutoUpdate.AFTER_FAILURES -> "Failures"
                YtDlpAutoUpdate.DAILY -> "Daily"
                YtDlpAutoUpdate.WEEKLY -> "Weekly"
            }
        },
        onSelect = viewModel::chooseAutoUpdate,
    )
}

private fun YtDlpUpdateState.subtitle(updatable: Boolean): String {
    if (!updatable) return "yt-dlp, updates with the app"
    val installed = installedVersion?.let { when {
            automatic -> "yt-dlp $it, updated by itself"
            userInstalled -> "yt-dlp $it, updated by you"
            else -> "yt-dlp $it"
        } } ?: "yt-dlp"
    return when (phase) {
        YtDlpUpdatePhase.CHECKING -> "Checking GitHub for a newer version…"
        YtDlpUpdatePhase.DOWNLOADING -> "Downloading $latestVersion…"
        YtDlpUpdatePhase.VERIFYING -> "Checking the download…"
        YtDlpUpdatePhase.INSTALLING -> "Installing…"
        YtDlpUpdatePhase.TESTING -> "Testing it with a song…"
        YtDlpUpdatePhase.DONE, YtDlpUpdatePhase.FAILED -> message ?: installed
        YtDlpUpdatePhase.IDLE -> when {
            updateAvailable -> "$latestVersion is out · $installed"
            message != null -> "$installed · $message"
            latestVersion != null -> "Up to date · $installed"
            else -> installed
        }
    }
}
