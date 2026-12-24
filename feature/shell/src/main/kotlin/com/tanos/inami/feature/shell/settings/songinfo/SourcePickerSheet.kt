package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.health.SheetButtons
import com.tanos.inami.feature.shell.health.SheetError
import com.tanos.inami.feature.shell.health.SheetHeader
import com.tanos.inami.feature.shell.health.SourceFootnote
import com.tanos.inami.feature.shell.health.SourceList

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourcePickerSheet(picker: SourcePicker) {
    val state by picker.state.collectAsStateWithLifecycle()
    val online by picker.online.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    ClosingSheet(state = state, onDismiss = picker::dismiss) { shown ->
        SheetHeader(
            icon = Icons.Rounded.LibraryMusic,
            title = if (shown.recommended) "Use these sources?" else "Where should song info come from?",
            body = if (shown.recommended) {
                "They are free, need no account and work well together. Each gets the title, artist, album and length of your songs."
            } else {
                "Pick at least one. Each gets the title, artist, album and length of your songs."
            },
        )
        SourceList(
            choices = shown.choices,
            picked = shown.picked,
            busy = shown.busy,
            onToggle = { haptic.toggleSwitch(); picker.toggle(it) },
            modifier = Modifier.weight(1f, fill = false),
        )
        SourceFootnote(picked = shown.pickedChoices, online = online)
        SheetError(shown.error)
        val loadFailed = shown.choices?.isEmpty() == true
        SheetButtons(
            confirm = when {
                loadFailed -> "Try again"
                !online && shown.pickedChoices.any { !it.isInstalled } -> "Turn on later"
                shown.recommended -> "Use them"
                else -> "Turn on"
            },
            decline = "Not now",
            enabled = loadFailed || shown.picked.isNotEmpty(),
            busy = shown.busy,
            onConfirm = {
                haptic.quickClick()
                if (loadFailed) picker.load() else picker.confirm()
            },
            onDecline = { haptic.quickClick(); picker.dismiss() },
        )
    }
}

/** A bottom sheet that is open while [state] isn't null and keeps its last content while it slides out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T : Any> ClosingSheet(
    state: T?,
    onDismiss: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.(T) -> Unit,
) {
    var last by remember { mutableStateOf(state) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(state) {
        if (state == null) sheetState.hide()
        last = state
    }
    val shown = state ?: last ?: return
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) { content(shown) }
    }
}
