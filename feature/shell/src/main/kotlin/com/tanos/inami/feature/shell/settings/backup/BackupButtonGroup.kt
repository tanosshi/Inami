package com.tanos.inami.feature.shell.settings.backup

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem

internal class CardAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/** The two directions of a backup card. With [quiet] neither of them is the main action of the page. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BackupButtonGroup(first: CardAction, second: CardAction, quiet: Boolean = false) {
    val haptic = LocalHapticController.current
    val firstInteraction = remember { MutableInteractionSource() }
    val secondInteraction = remember { MutableInteractionSource() }
    val run = { action: CardAction ->
        haptic.quickClick()
        action.onClick()
    }
    ButtonGroup(
        overflowIndicator = { menuState -> ButtonGroupDefaults.OverflowIndicator(menuState) },
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(first to firstInteraction, second to secondInteraction).forEachIndexed { index, (action, interaction) ->
            customItem(
                buttonGroupContent = {
                    val modifier = Modifier.weight(1f).animateWidth(interaction)
                    if (index == 0 && !quiet) {
                        Button(
                            onClick = { run(action) },
                            shapes = ButtonDefaults.shapes(),
                            interactionSource = interaction,
                            modifier = modifier,
                        ) { BackupButtonLabel(action) }
                    } else {
                        FilledTonalButton(
                            onClick = { run(action) },
                            shapes = ButtonDefaults.shapes(),
                            interactionSource = interaction,
                            modifier = modifier,
                        ) { BackupButtonLabel(action) }
                    }
                },
                menuContent = { menuState ->
                    InamiDropdownMenuItem(
                        text = action.label,
                        leadingIcon = { Icon(action.icon, contentDescription = null) },
                        onClick = {
                            menuState.dismiss()
                            run(action)
                        },
                    )
                },
            )
        }
    }
}

@Composable
private fun BackupButtonLabel(action: CardAction) {
    Icon(action.icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(action.label)
}
