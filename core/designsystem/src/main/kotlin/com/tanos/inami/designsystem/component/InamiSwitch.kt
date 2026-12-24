package com.tanos.inami.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.designsystem.InamiMotion

/**
 * The app's switch: the selected thumb carries a check that pops in, so on and off read without colour alone.
 * [checkedIcon] replaces it when "on" isn't the whole truth.
 */
@Composable
fun InamiSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors(),
    interactionSource: MutableInteractionSource? = null,
    checkedIcon: ImageVector = Icons.Rounded.Check,
) {
    val motion = InamiMotion.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        interactionSource = interactionSource,
        thumbContent = {
            AnimatedVisibility(
                visible = checked,
                enter = scaleIn(motion.fastSpatial()) + fadeIn(motion.fastEffects()),
                exit = scaleOut(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
            ) {
                AnimatedContent(checkedIcon, transitionSpec = motion.crossfade(), label = "switchThumbIcon") { icon ->
                    Icon(icon, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize))
                }
            }
        },
    )
}
