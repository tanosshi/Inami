package com.tanos.inami.designsystem.input

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.secondaryClickable(onSecondaryClick: () -> Unit): Modifier = onPointerEvent(
    PointerEventType.Press,
    pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial,
) { event ->
    if (event.button == PointerButton.Secondary && event.changes.none { it.isConsumed }) {
        event.changes.forEach { it.consume() }
        onSecondaryClick()
    }
}

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.modifiedPrimaryClickable(
    onCtrlClick: () -> Unit,
    onShiftClick: () -> Unit,
): Modifier = onPointerEvent(PointerEventType.Press) { event ->
    if (event.button == PointerButton.Primary) {
        val action = when {
            event.keyboardModifiers.isShiftPressed -> onShiftClick
            event.keyboardModifiers.isCtrlPressed -> onCtrlClick
            else -> null
        }
        if (action != null) {
            event.changes.forEach { it.consume() }
            action()
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.trackPointerPosition(onPositionChanged: (androidx.compose.ui.geometry.Offset) -> Unit): Modifier = this
    .onPointerEvent(PointerEventType.Move, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial) { event ->
        event.changes.firstOrNull()?.position?.let(onPositionChanged)
    }
    .onPointerEvent(PointerEventType.Press, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial) { event ->
        event.changes.firstOrNull()?.position?.let(onPositionChanged)
    }
