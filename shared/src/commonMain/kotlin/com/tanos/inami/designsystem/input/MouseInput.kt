package com.tanos.inami.designsystem.input

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset

expect fun Modifier.secondaryClickable(onSecondaryClick: () -> Unit): Modifier

expect fun Modifier.modifiedPrimaryClickable(
    onCtrlClick: () -> Unit,
    onShiftClick: () -> Unit,
): Modifier

expect fun Modifier.trackPointerPosition(onPositionChanged: (Offset) -> Unit): Modifier
