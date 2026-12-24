package com.tanos.inami.feature.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.health.rememberFeatureStatus
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus
import com.tanos.inami.model.needs

/** What a page without lyrics offers besides looking again. */
internal class LyricsSourcePrompt(val message: String, val action: String, val onAction: () -> Unit)

/** Null while online lyrics are set up; runs [onReady] once the person has set them up from here. */
@Composable
internal fun rememberLyricsSourcePrompt(onReady: () -> Unit): LyricsSourcePrompt? {
    val health = LocalFeatureHealth.current
    val status by rememberFeatureStatus(FeatureId.ONLINE_LYRICS)
    val missing = status?.needs?.isNotEmpty() == true || status == FeatureStatus.Off
    var wasMissing by remember { mutableStateOf(false) }
    LaunchedEffect(missing) {
        if (wasMissing && !missing) onReady()
        wasMissing = missing
    }
    return remember(status, health) {
        when {
            status == FeatureStatus.Off ->
                LyricsSourcePrompt("No lyrics yet", "Look online too") { health.turnOn(FeatureId.ONLINE_LYRICS) }
            missing -> LyricsSourcePrompt("No lyrics source yet", "Choose sources") { health.fix(FeatureId.ONLINE_LYRICS) }
            else -> null
        }
    }
}
