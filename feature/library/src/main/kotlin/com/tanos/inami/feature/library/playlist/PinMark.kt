package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion

/** The pin beside a pinned playlist's title; pops in when it is pinned. */
@Composable
internal fun PinMark(pinned: Boolean, modifier: Modifier = Modifier) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = pinned,
        enter = fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f),
        exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f),
        modifier = modifier,
    ) {
        Icon(
            Icons.Rounded.PushPin,
            contentDescription = "Pinned",
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** A cover tile with the pin on its corner: round, so it reads as something else than the square kind badge. */
@Composable
internal fun PinnedCover(pinned: Boolean, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    Box {
        content()
        AnimatedVisibility(
            visible = pinned,
            enter = fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f),
            exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f),
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
        ) {
            Box(
                Modifier.size(28.dp).background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PushPin,
                    contentDescription = "Pinned",
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
