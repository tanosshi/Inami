package com.tanos.inami.feature.shell.screens

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier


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
            animationSpec = InamiMotion.current.fastEffects(),
            initialAlpha = 0.6f,
        ) + scaleIn(
            initialScale = 0.992f,
            animationSpec = InamiMotion.current.fastSpatial(),
        ),
    ) {
        content()
    }
}
