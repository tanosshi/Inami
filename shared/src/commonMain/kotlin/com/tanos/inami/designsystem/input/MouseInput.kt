package com.tanos.inami.designsystem.input

import androidx.compose.ui.Modifier

expect fun Modifier.secondaryClickable(onSecondaryClick: () -> Unit): Modifier

expect fun Modifier.modifiedPrimaryClickable(
    onCtrlClick: () -> Unit,
    onShiftClick: () -> Unit,
): Modifier
