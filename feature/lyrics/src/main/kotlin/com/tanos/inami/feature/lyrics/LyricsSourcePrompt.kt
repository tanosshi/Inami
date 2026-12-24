package com.tanos.inami.feature.lyrics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.health.rememberFeatureStatus
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus
import com.tanos.inami.model.needs

/** What a page without lyrics offers besides looking again. */
internal class LyricsSourcePrompt(
    val message: String,
    val action: String,
    /** Set when this is only a suggestion, which a "No thanks" ends for good. */
    val onDecline: (() -> Unit)? = null,
    val onAction: () -> Unit,
)

/** Null while online lyrics are set up; runs [onReady] once the person has set them up from here. */
@Composable
internal fun rememberLyricsSourcePrompt(onReady: () -> Unit): LyricsSourcePrompt? {
    val health = LocalFeatureHealth.current
    val status by rememberFeatureStatus(FeatureId.ONLINE_LYRICS)
    val mayOffer by remember(health) { health.mayOffer(FeatureId.ONLINE_LYRICS) }.collectAsStateWithLifecycle(false)
    val missing = status?.needs?.isNotEmpty() == true || status == FeatureStatus.Off
    var wasMissing by remember { mutableStateOf(false) }
    LaunchedEffect(missing) {
        if (wasMissing && !missing) onReady()
        wasMissing = missing
    }
    return remember(status, health, mayOffer) {
        when {
            status == FeatureStatus.Off -> if (!mayOffer) {
                null
            } else {
                LyricsSourcePrompt(
                    message = "No lyrics in this file",
                    action = "Look online",
                    onDecline = { health.stopOffering(FeatureId.ONLINE_LYRICS) },
                ) { health.turnOn(FeatureId.ONLINE_LYRICS) }
            }
            missing -> LyricsSourcePrompt("No lyrics source yet", "Choose sources") { health.fix(FeatureId.ONLINE_LYRICS) }
            else -> null
        }
    }
}

@Composable
internal fun LyricsSourceButtons(prompt: LyricsSourcePrompt, color: Color) {
    val haptic = LocalHapticController.current
    val colors = ButtonDefaults.textButtonColors(contentColor = color)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        prompt.onDecline?.let { decline ->
            TextButton(
                onClick = {
                    haptic.quickClick()
                    decline()
                },
                colors = colors,
                shapes = ButtonDefaults.shapes(),
            ) { Text("No thanks") }
        }
        TextButton(
            onClick = {
                haptic.quickClick()
                prompt.onAction()
            },
            colors = colors,
            shapes = ButtonDefaults.shapes(),
        ) { Text(prompt.action) }
    }
}
