package com.tanos.inami.feature.shell.lyricseditor

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.LyricsSidecar
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape

@Composable
internal fun LyricsSaveSheet(state: LyricsEditorState, actions: LyricsEditorActions) {
    ModalBottomSheet(
        onDismissRequest = actions.closeSave,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetGesturesEnabled = !state.saving,
    ) { LyricsSaveSheetContent(state, actions) }
}

@Composable
internal fun LyricsSaveSheetContent(state: LyricsEditorState, actions: LyricsEditorActions) {
    val haptic = LocalHapticController.current
    val height = ButtonDefaults.MediumContainerHeight
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Save your lyrics", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                "Searches won't replace them. You can go back to the original from the menu at any time.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val untimed = remember(state.document) { state.document.untimedLines }
        if (state.document.isTimed && untimed > 0) {
            Note("${lineCount(untimed)} without a time. Inami spreads ${if (untimed == 1) "it" else "them"} between the lines around.")
        }
        state.sidecar?.let { sidecar -> BesideSongRow(sidecar, state, actions) }
        state.saveProblem?.let { Note(it, error = true) }
        Button(
            onClick = {
                haptic.quickClick()
                actions.save()
            },
            enabled = state.canSave || state.saving,
            shapes = buttonShapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
            modifier = Modifier.fillMaxWidth().heightIn(min = height),
        ) {
            AnimatedContent(state.saving, transitionSpec = InamiMotion.current.crossfade(), contentAlignment = Alignment.Center, label = "saving") { saving ->
                if (saving) {
                    LoadingIndicator(Modifier.size(32.dp), color = LocalContentColor.current)
                } else {
                    Text("Save", style = MaterialTheme.typography.titleMediumEmphasized)
                }
            }
        }
    }
}

@Composable
private fun BesideSongRow(sidecar: LyricsSidecar, state: LyricsEditorState, actions: LyricsEditorActions) {
    val haptic = LocalHapticController.current
    SegmentedListItem(
        index = 0,
        count = 1,
        enabled = !state.saving,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        onClick = {
            haptic.toggleSwitch()
            actions.setBesideSong(!state.besideSong)
        },
        modifier = Modifier.semantics(mergeDescendants = true) {
            role = Role.Switch
            stateDescription = if (state.besideSong) "On" else "Off"
        },
    ) {
        Column(Modifier.weight(1f)) {
            Text("Also save next to the song", style = MaterialTheme.typography.titleMediumEmphasized)
            Text(
                when {
                    sidecar.access != null -> "For other apps. Android asks for the folder \u201C${sidecar.folder}\u201D first."
                    sidecar.exists -> "Replaces ${sidecar.fileName}. Going back to the original restores it."
                    else -> "Other apps can use it too. Makes ${sidecar.fileName}."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        InamiSwitch(checked = state.besideSong, onCheckedChange = null, enabled = !state.saving)
    }
}

@Composable
private fun Note(text: String, error: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (error) colors.errorContainer else colors.tertiaryContainer,
        shape = cardShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 4.dp),
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) { Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp)) }
}
