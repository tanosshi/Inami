package com.tanos.inami.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * M3 extended FAB scroll behaviour: collapses to an icon FAB while content scrolls down and expands again
 * when it scrolls back up. Attach with `Modifier.nestedScroll(state)` on a parent of the scrolling list.
 */
@Stable
class FabScrollState internal constructor() : NestedScrollConnection {
    var expanded by mutableStateOf(true)
        private set

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y < -SCROLL_SLOP) expanded = false else if (available.y > SCROLL_SLOP) expanded = true
        return Offset.Zero
    }
}

@Composable
fun rememberFabScrollState(): FabScrollState = remember { FabScrollState() }

private const val SCROLL_SLOP = 1f
