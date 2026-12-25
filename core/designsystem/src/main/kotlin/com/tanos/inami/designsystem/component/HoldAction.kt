package com.tanos.inami.designsystem.component

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics

/**
 * Gives a Material button that only knows taps a second action for holding it. Once the hold counts, the tap that
 * would follow is dropped. A null [onHold] leaves the button as it is.
 */
fun Modifier.holdAction(label: String, onHold: (() -> Unit)?): Modifier = if (onHold == null) {
    this
} else {
    composed {
        val currentOnHold by rememberUpdatedState(onHold)
        semantics {
            onLongClick(label) {
                currentOnHold()
                true
            }
        }.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val letGo = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    waitForUpOrCancellation(PointerEventPass.Initial)
                    true
                }
                if (letGo != null) return@awaitEachGesture
                currentOnHold()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    }
}
