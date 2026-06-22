package com.tanos.inami.feature.shell.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin

@Composable
internal fun DetailScreenEntrance(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        visible = true
    }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxSize(),
        enter = fadeIn(tween(durationMillis = 150, delayMillis = 25)) +
            scaleIn(
                initialScale = 0.965f,
                transformOrigin = TransformOrigin(0.5f, 0.32f),
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            ) +
            slideInVertically(
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                initialOffsetY = { it / 18 },
            ),
    ) {
        content()
    }
}

@Composable
internal fun SettingsStyleScreenEntrance(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        visible = true
    }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxSize(),
        enter = fadeIn(
            animationSpec = tween(60, easing = LinearOutSlowInEasing),
            initialAlpha = 0.6f,
        ) + scaleIn(
            initialScale = 0.992f,
            animationSpec = tween(90, easing = LinearOutSlowInEasing),
        ),
    ) {
        content()
    }
}
