package com.tanos.inami.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object InamiModifiers {

    val ScreenPadding: Dp = 16.dp

    val ContentMaxWidth: Dp = 640.dp
}

fun Modifier.screenPadding(): Modifier = this.padding(InamiModifiers.ScreenPadding)

fun Modifier.readableWidth(): Modifier = this
    .fillMaxWidth()
    .widthIn(max = InamiModifiers.ContentMaxWidth)

@Composable
fun Modifier.clipToCardShape(): Modifier = this.clip(MaterialTheme.shapes.medium)

@Composable
fun Modifier.cardShadow(elevation: Dp = 6.dp): Modifier =
    this.shadow(elevation = elevation, shape = MaterialTheme.shapes.medium)

val TopStart: Alignment = Alignment.TopStart
