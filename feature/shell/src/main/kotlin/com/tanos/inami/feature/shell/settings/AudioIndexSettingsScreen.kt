package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.audio.AudioIndexController
import com.tanos.inami.data.audio.AudioIndexStatus
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.shell.settings.songinfo.grouped
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AudioIndexViewModel @Inject constructor(
    private val controller: AudioIndexController,
) : ViewModel() {
    val status: StateFlow<AudioIndexStatus?> = controller.status
        .map { status -> status as AudioIndexStatus? }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var resetting by mutableStateOf(false)
        private set

    fun start() {
        viewModelScope.launch { runCatching { controller.schedule() } }
    }

    fun stop() = controller.stop()

    fun reset() {
        if (resetting) return
        resetting = true
        viewModelScope.launch {
            controller.reset()
            resetting = false
        }
    }
}

@Composable
fun AudioIndexRoute(
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: AudioIndexViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    AudioIndexScreen(
        status = status,
        resetting = viewModel.resetting,
        onStart = viewModel::start,
        onStop = viewModel::stop,
        onReset = viewModel::reset,
        contentPadding = contentPadding,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AudioIndexScreen(
    status: AudioIndexStatus?,
    resetting: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onReset: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val haptic = LocalHapticController.current
    var confirmReset by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (status == null) {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            return@Column
        }
        if (status.total == 0) {
            EmptyIndexCard()
            return@Column
        }
        IndexHero(status)
        SignalChain(stages = status.stages())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { haptic.quickClick(); onStart() },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f),
                enabled = !status.isWorking && !status.isComplete,
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = when {
                        status.isWorking -> "Working"
                        status.isComplete -> "Everything measured"
                        else -> "Index now"
                    },
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            FilledTonalButton(
                onClick = { haptic.quickClick(); onStop() },
                shapes = ButtonDefaults.shapes(),
                enabled = status.isWorking,
            ) { Text("Stop") }
        }
        TextButton(
            onClick = { haptic.quickClick(); confirmReset = true },
            enabled = !resetting && !status.running,
        ) {
            Icon(Icons.Filled.Waves, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Clear measurements", modifier = Modifier.padding(start = 8.dp))
        }
        SettingsExplainer(
            "Analysis reads a few short windows of each song on this device. It keeps running while the app is in the " +
                "background, resumes after a restart, and never decodes a song twice unless the way it is measured changes.",
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Clear measurements?") },
            text = {
                Text(
                    "Every loudness, tempo, impact, brightness and density value is deleted and measured again. " +
                        "Smart Shuffle falls back to genre and level until the pass finishes.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    haptic.quickClick()
                    onReset()
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IndexHero(status: AudioIndexStatus) {
    val percent = (status.fraction * 100).toInt()
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(colors.primary, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.displaySmallEmphasized.tabularFigures(),
                            maxLines = 1,
                        )
                        Text(
                            text = " measured",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(bottom = 5.dp, start = 4.dp),
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = "${status.done} of ${status.total} songs",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onPrimaryContainer.copy(alpha = 0.78f),
                    )
                }
            }
            when {
                status.running -> {
                    LinearWavyProgressIndicator(
                        progress = { status.fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        if (status.remaining > 0) "Analysing now · ${status.remaining} left" else "Finishing up",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                status.passActive && status.queued -> {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text("Queued · ${status.queuedLabel}", style = MaterialTheme.typography.bodyMedium)
                }
                status.isComplete && status.skipped > 0 -> Text(
                    "Every song is handled. ${status.skipped} could not be read and stay on genre and level.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                status.isComplete -> Text("Every song is measured.", style = MaterialTheme.typography.bodyMedium)
                else -> Text("${status.remaining} songs still to measure.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun EmptyIndexCard() {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(32.dp))
            Text("No songs to analyse yet", style = MaterialTheme.typography.titleMediumEmphasized)
            Text(
                "Import or scan your library and analysis starts on its own, in the background.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun AudioIndexStatus.stages(): List<SignalStage> {
    val cover = { covered: Int, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector ->
        val complete = total > 0 && covered >= total
        SignalStage(
            icon = icon,
            title = label,
            value = if (complete) "$covered of $total" else "$covered of $total · ${total - covered} left",
            detail = when {
                complete -> "Measured"
                running -> "Measuring now"
                passActive -> "Queued for this pass"
                else -> "Not measured yet"
            },
            state = when {
                complete -> StageState.ACTIVE
                running -> StageState.PROCESSING
                skipped > 0 -> StageState.WARNING
                passActive -> StageState.UNTOUCHED
                else -> StageState.IDLE
            },
        )
    }
    return listOf(
        cover(loudness, "Loudness", Icons.Filled.Equalizer),
        cover(tempoImpact, "Tempo and impact", Icons.Filled.Speed),
        cover(brightness, "Brightness", Icons.Filled.Bolt),
        cover(density, "Density", Icons.Filled.Waves),
    )
}

@Composable
internal fun AudioIndexSummaryRow(
    onOpen: () -> Unit,
    viewModel: AudioIndexViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val subtitle = when {
        status == null -> "Reading the library"
        status!!.total == 0 -> "Starts after a library scan"
        status!!.running -> "Analysing ${status!!.done.grouped()} of ${status!!.total.grouped()} songs"
        status!!.isComplete -> "All ${status!!.total.grouped()} songs measured"
        status!!.passActive -> "${status!!.remaining.grouped()} songs queued"
        else -> "${status!!.remaining.grouped()} of ${status!!.total.grouped()} songs left"
    }
    val running = status?.running == true
    SettingsNavigationRow(
        icon = Icons.Filled.GraphicEq,
        title = "Audio analysis",
        subtitle = subtitle,
        onClick = onOpen,
        trailing = {
            if (running) {
                LoadingIndicator(Modifier.size(24.dp))
            } else {
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
    if (status?.passActive == true) {
        Box(
            Modifier
                .settingsRole(SettingsItemRole.ATTACHED)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            val fraction = status!!.fraction
            if (fraction > 0f) {
                LinearWavyProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
