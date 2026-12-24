package com.tanos.inami.designsystem.health

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.FeatureHealth
import com.tanos.inami.data.NoFeatureHealth
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus

val LocalFeatureHealth = staticCompositionLocalOf<FeatureHealth> { NoFeatureHealth }

/** Null until the first look at the facts is done, so nothing flashes a warning while a page opens. */
@Composable
fun rememberFeatureStatus(id: FeatureId): State<FeatureStatus?> {
    val health = LocalFeatureHealth.current
    val status = remember(health, id) { health.status(id) }
    return status.collectAsStateWithLifecycle(initialValue = health.statusNow(id))
}

/** What the thumb of a switched-on switch shows. */
val FeatureStatus?.thumbIcon: ImageVector
    get() = when (this) {
        is FeatureStatus.Partly, is FeatureStatus.Blocked -> Icons.Rounded.PriorityHigh
        is FeatureStatus.Paused -> Icons.Rounded.Pause
        FeatureStatus.Off, FeatureStatus.Working, null -> Icons.Rounded.Check
    }
