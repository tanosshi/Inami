package com.tanos.inami.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.feature.player.style.LocalPlayerStyle
import com.tanos.inami.feature.player.style.PressScaleBox
import com.tanos.inami.feature.player.style.glass
import com.tanos.inami.feature.player.style.playerInk
import com.tanos.inami.feature.player.style.softDisc
import com.tanos.inami.model.PlaybackRate
import com.tanos.inami.model.PlayerControlStyle

/**
 * What the top bar says about playback that is not as usual: a changed speed or pitch, which opens its sheet, and
 * a running sleep timer. Emits its parts straight into the caller's row; [itemModifier] goes on each of them.
 */
@Composable
internal fun PlaybackNotes(
    rate: PlaybackRate?,
    timer: String?,
    onOpenSpeed: () -> Unit,
    itemModifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val shownRate = rememberLastShown(rate)
    AnimatedVisibility(
        visible = rate != null,
        modifier = itemModifier,
        enter = fadeIn(motion.effects()) + scaleIn(motion.fastSpatial(), initialScale = 0.8f),
        exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.8f),
        label = "rateNote",
    ) {
        shownRate?.let { RateNote(it, onOpenSpeed) }
    }
    if (timer != null) {
        Text(
            text = timer,
            style = MaterialTheme.typography.labelMedium,
            color = when (LocalPlayerStyle.current.controlStyle) {
                PlayerControlStyle.MATERIAL -> MaterialTheme.colorScheme.primary
                PlayerControlStyle.GLASS -> playerInk.copy(alpha = 0.85f)
                PlayerControlStyle.PLAIN -> playerInk.copy(alpha = 0.7f)
            },
            maxLines = 1,
            modifier = itemModifier,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RateNote(rate: PlaybackRate, onOpen: () -> Unit) {
    val text = rate.shortLabel() ?: return
    val haptic = LocalHapticController.current
    val style = LocalPlayerStyle.current
    val pill = style.speedNoteInPill
    val description = "${rate.summary()}. Change speed and pitch"
    val open = {
        haptic.raindropSplashClean()
        onOpen()
    }
    val label: @Composable () -> Unit = {
        Text(text, style = MaterialTheme.typography.labelMediumEmphasized, maxLines = 1, softWrap = false)
    }
    val sidePadding = if (pill) 12.dp else 8.dp
    if (style.controlStyle == PlayerControlStyle.MATERIAL) {
        val modifier = Modifier
            .semantics { contentDescription = description }
            .defaultMinSize(minWidth = 48.dp, minHeight = NoteHeight)
        val padding = PaddingValues(horizontal = sidePadding)
        if (pill) {
            FilledTonalButton(
                onClick = open,
                shapes = ButtonDefaults.shapes(),
                modifier = modifier,
                contentPadding = padding,
            ) { label() }
        } else {
            TextButton(
                onClick = open,
                shapes = ButtonDefaults.shapes(),
                modifier = modifier,
                contentPadding = padding,
            ) { label() }
        }
        return
    }
    val container = when {
        !pill -> Modifier.clip(CircleShape)
        style.controlStyle == PlayerControlStyle.GLASS -> Modifier.glass(CircleShape)
        else -> Modifier.softDisc(CircleShape)
    }
    PressScaleBox(
        onClick = open,
        enabled = true,
        label = description,
        modifier = Modifier.height(NoteHeight).then(container),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = playerInk,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = sidePadding),
        )
    }
}

/** Room the notes take beside the bar's buttons, for whatever has to make way for them. */
internal fun playbackNotesWidth(rate: PlaybackRate?, timer: String?): Dp =
    (if (rate != null) RateNoteWidth else 0.dp) + (if (timer != null) TimerNoteWidth else 0.dp)

private val NoteHeight = 32.dp
private val RateNoteWidth = 64.dp
private val TimerNoteWidth = 56.dp
