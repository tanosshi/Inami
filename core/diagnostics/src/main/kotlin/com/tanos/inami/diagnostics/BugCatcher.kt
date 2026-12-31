package com.tanos.inami.diagnostics

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import kotlin.math.roundToInt

/** The handle at the edge of the screen that marks a bug, and the sheet that asks what it was. Testers build only. */
@Composable
fun BugCatcher() {
    if (!ProfiledDiagnostics.testing) return
    val draft by ProfiledDiagnostics.draft.collectAsStateWithLifecycle()
    BugHandle()
    draft?.let { BugSheet(it) }
}

@Composable
private fun BugHandle() {
    val haptic = LocalHapticController.current
    var place by rememberSaveable { mutableFloatStateOf(HANDLE_START) }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val room = with(LocalDensity.current) { (maxHeight - HandleHeight).toPx() }.coerceAtLeast(1f)
        Surface(
            onClick = {
                haptic.heavyCameraShutter()
                ProfiledDiagnostics.startBug()
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, (place * room).roundToInt()) }
                .draggable(rememberDraggableState { place = (place + it / room).coerceIn(0f, 1f) }, Orientation.Vertical)
                .size(HandleWidth, HandleHeight),
            shape = cardShape(topStart = 20.dp, bottomStart = 8.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.BugReport, contentDescription = "Mark a bug", modifier = Modifier.size(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BugSheet(draft: BugDraft) {
    val haptic = LocalHapticController.current
    var kind by rememberSaveable(draft.id) { mutableStateOf(BugKind.LOOKS) }
    var time by rememberSaveable(draft.id) { mutableStateOf(BugTime.NOW) }
    var note by rememberSaveable(draft.id) { mutableStateOf("") }
    val saving = draft.step == BugStep.SAVING
    val save = { ProfiledDiagnostics.saveBug(kind, time, note) }
    // Swiping the sheet away keeps the bug: losing the moment is worse than one bug too many in the list.
    InamiSheet(
        title = "What went wrong?",
        subtitle = "The screen, the song and the log are already kept.",
        onDismiss = { ProfiledDiagnostics.saveBug(kind, time, note, closing = true) },
    ) {
        InamiConnectedChoiceGroup(BugKind.entries, kind, { kind = it }, { it.label }, maxPerLine = 3)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("When", style = MaterialTheme.typography.titleSmallEmphasized, modifier = Modifier.semantics { heading() })
            InamiConnectedChoiceGroup(BugTime.entries, time, { time = it }, { it.label })
        }
        OutlinedTextField(
            value = note,
            onValueChange = { note = it.take(MAX_NOTE) },
            label = { Text("Note") },
            supportingText = { Text("What you did, and what you expected instead") },
            shape = cardShapes.large,
            minLines = 2,
            maxLines = 6,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
        )
        if (draft.step == BugStep.FAILED) {
            Text(
                "Couldn't keep this bug. Free up some space on the phone, then save again.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val height = ButtonDefaults.MediumContainerHeight
            FilledTonalButton(
                onClick = {
                    haptic.quickClick()
                    ProfiledDiagnostics.dropBug()
                },
                enabled = !saving,
                modifier = Modifier.weight(1f).height(height),
                shapes = buttonShapesFor(height),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) { Text("Discard", style = MaterialTheme.typography.titleMedium, maxLines = 1) }
            Button(
                onClick = {
                    haptic.successPulse()
                    save()
                },
                enabled = !saving,
                modifier = Modifier.weight(1f).height(height),
                shapes = buttonShapesFor(height),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                if (saving) LoadingIndicator(Modifier.size(32.dp)) else Text("Save", style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
        }
    }
}

private val HandleWidth = 32.dp
private val HandleHeight = 56.dp
private const val HANDLE_START = 0.35f
private const val MAX_NOTE = 2_000
