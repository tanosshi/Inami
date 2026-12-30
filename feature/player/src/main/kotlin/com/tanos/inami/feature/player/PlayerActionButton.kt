package com.tanos.inami.feature.player

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import com.tanos.inami.feature.player.style.LocalPlayerStyle
import com.tanos.inami.feature.player.style.StyledIconButton
import com.tanos.inami.feature.player.style.icon
import com.tanos.inami.model.PlayerControlStyle
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.RepeatMode

internal fun PlayerCustomAction.icon(state: PlayerUiState): ImageVector = when (this) {
    PlayerCustomAction.LIKE -> state.suggestionAdd?.let { if (it.added) Icons.Filled.Check else Icons.Filled.Add }
        ?: if (state.isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder
    PlayerCustomAction.SLEEP_TIMER -> Icons.Filled.Bedtime
    PlayerCustomAction.LYRICS -> Icons.Filled.Lyrics
    PlayerCustomAction.QUEUE -> Icons.AutoMirrored.Filled.QueueMusic
    PlayerCustomAction.SHUFFLE -> if (state.onlineRadioShuffle) Icons.Filled.Radio else Icons.Filled.Shuffle
    PlayerCustomAction.REPEAT -> if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat
    PlayerCustomAction.COMMENTS -> Icons.AutoMirrored.Filled.Comment
    PlayerCustomAction.AMBIENCE -> Icons.Filled.Waves
}

internal fun PlayerCustomAction.isActive(state: PlayerUiState, lyricsShown: Boolean): Boolean = when (this) {
    PlayerCustomAction.LIKE -> state.suggestionAdd?.added ?: state.isLiked
    PlayerCustomAction.SLEEP_TIMER -> state.sleepTimerActive
    PlayerCustomAction.AMBIENCE -> state.ambienceOn
    PlayerCustomAction.LYRICS -> lyricsShown
    PlayerCustomAction.SHUFFLE -> state.shuffleEnabled
    PlayerCustomAction.REPEAT -> state.repeatMode != RepeatMode.OFF
    else -> false
}

internal enum class ActionButtonVariant { ICON, DISC, PILL }

@Composable
internal fun PlayerActionButton(
    action: PlayerCustomAction,
    state: PlayerUiState,
    lyricsShown: Boolean,
    /** Looks unavailable but still answers, so a tap or hold can say what is missing. */
    dimmed: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    variant: ActionButtonVariant = ActionButtonVariant.ICON,
) {
    val controlStyle = LocalPlayerStyle.current.controlStyle
    val active = action.isActive(state, lyricsShown)
    val scheme = MaterialTheme.colorScheme
    val iconTint by animateColorAsState(
        targetValue = when {
            dimmed -> scheme.onSurfaceVariant.copy(alpha = 0.35f)
            controlStyle != PlayerControlStyle.MATERIAL && active -> scheme.onSurface
            controlStyle == PlayerControlStyle.GLASS -> scheme.onSurface.copy(alpha = 0.85f)
            active -> scheme.onSecondaryContainer
            else -> scheme.onSurfaceVariant
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "playerActionTint",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            controlStyle == PlayerControlStyle.GLASS -> scheme.onSurface.copy(alpha = if (active && !dimmed) 0.26f else 0.10f)
            controlStyle == PlayerControlStyle.PLAIN && variant == ActionButtonVariant.DISC -> scheme.onSurface.copy(alpha = if (active) 0.24f else 0.12f)
            controlStyle == PlayerControlStyle.PLAIN -> scheme.onSurface.copy(alpha = 0f)
            active && !dimmed -> scheme.secondaryContainer
            else -> scheme.secondaryContainer.copy(alpha = 0f)
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "playerActionContainer",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cornerPercent by animateIntAsState(
        targetValue = if (controlStyle == PlayerControlStyle.MATERIAL && (active || pressed)) ActiveActionCornerPercent else 50,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "playerActionCorner",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && controlStyle != PlayerControlStyle.MATERIAL) 0.88f else 1f,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "playerActionPress",
    )
    val shape = RoundedCornerShape(cornerPercent.coerceIn(0, 50))
    val sizing = when {
        variant == ActionButtonVariant.PILL -> Modifier.height(48.dp).widthIn(min = 64.dp)
        controlStyle == PlayerControlStyle.GLASS -> Modifier.size(48.dp).padding(3.dp)
        variant == ActionButtonVariant.DISC -> Modifier.size(44.dp).padding(4.dp)
        else -> Modifier.size(48.dp).padding(2.dp)
    }
    val edge = if (controlStyle == PlayerControlStyle.GLASS) {
        Modifier.border(
            1.dp,
            Brush.verticalGradient(listOf(scheme.onSurface.copy(alpha = 0.30f), scheme.onSurface.copy(alpha = 0.06f))),
            shape,
        )
    } else {
        Modifier
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .then(sizing)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .drawBehind { drawRect(containerColor) }
            .then(edge)
            .semantics { this.selected = active }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        val label = action.displayLabel(state, lyricsShown)
        Crossfade(targetState = action.icon(state), animationSpec = InamiMotion.current.fastEffects(), label = "actionIcon") { icon ->
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = if (variant == ActionButtonVariant.DISC) Modifier.size(20.dp) else Modifier,
            )
        }
    }
}

private const val ActiveActionCornerPercent = 30

@Composable
internal fun TopActionsMoreButton(
    actions: List<PlayerCustomAction>,
    state: PlayerUiState,
    lyricsShown: Boolean,
    onAction: (PlayerCustomAction) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        StyledIconButton(Icons.Filled.MoreVert, "More actions", { open = true })
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { action ->
                InamiDropdownMenuItem(
                    text = action.displayLabel(state, lyricsShown),
                    leadingIcon = { Icon(action.icon(state), contentDescription = null) },
                    onClick = {
                        open = false
                        onAction(action)
                    },
                )
            }
        }
    }
}
