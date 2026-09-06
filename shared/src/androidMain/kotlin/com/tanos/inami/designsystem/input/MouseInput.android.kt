package com.tanos.inami.designsystem.input

import androidx.compose.ui.Modifier

actual fun Modifier.secondaryClickable(onSecondaryClick: () -> Unit): Modifier = this

actual fun Modifier.modifiedPrimaryClickable(
    onCtrlClick: () -> Unit,
    onShiftClick: () -> Unit,
): Modifier = this

actual fun Modifier.trackPointerPosition(onPositionChanged: (androidx.compose.ui.geometry.Offset) -> Unit): Modifier = this
