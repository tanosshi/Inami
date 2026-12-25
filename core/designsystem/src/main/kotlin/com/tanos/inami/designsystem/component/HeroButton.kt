package com.tanos.inami.designsystem.component

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.buttonShapesFor

/** A button on the coloured card at the top of a page; only one of them is [primary]. [container] and [content] follow a card that isn't in the main colour. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HeroButton(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val onCard = LocalContentColor.current
    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = { haptic.quickClick(); onClick() },
        enabled = enabled,
        shapes = buttonShapesFor(height),
        colors = if (primary) {
            ButtonDefaults.buttonColors(
                containerColor = container,
                contentColor = content,
                disabledContainerColor = onCard.copy(alpha = DISABLED_FILL),
                disabledContentColor = onCard.copy(alpha = DISABLED_INK),
            )
        } else {
            ButtonDefaults.buttonColors(containerColor = colors.surfaceContainerLowest, contentColor = colors.onSurface)
        },
        contentPadding = ButtonDefaults.contentPaddingFor(height),
        modifier = modifier.heightIn(min = height),
    ) { Text(label, style = MaterialTheme.typography.titleMediumEmphasized, textAlign = TextAlign.Center) }
}

private const val DISABLED_FILL = 0.16f
private const val DISABLED_INK = 0.5f
