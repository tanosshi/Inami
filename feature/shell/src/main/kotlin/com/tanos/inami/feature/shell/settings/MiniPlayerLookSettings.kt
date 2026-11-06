package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion

/** A drawn mini player that follows the two mini player switches below it. */
@Composable
internal fun MiniPlayerLookPreview(skipButton: Boolean, playButtonFilled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val playContainer by animateColorAsState(
        if (playButtonFilled) colors.secondaryContainer else Color.Transparent,
        motion.fastEffects(),
        label = "previewPlayContainer",
    )
    val playContent by animateColorAsState(
        if (playButtonFilled) colors.onSecondaryContainer else colors.onSurface,
        motion.fastEffects(),
        label = "previewPlayContent",
    )
    Column(Modifier.fillMaxWidth().clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = "Mini player", subtitle = "Controls beside the playing song.")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceContainerHighest)
                .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(40.dp).clip(MaterialTheme.shapes.medium).background(colors.primary.copy(alpha = 0.35f)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth(0.6f).height(8.dp).clip(CircleShape).background(colors.onSurface.copy(alpha = 0.7f)))
                Box(Modifier.fillMaxWidth(0.4f).height(6.dp).clip(CircleShape).background(colors.onSurfaceVariant.copy(alpha = 0.45f)))
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(playContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Pause, contentDescription = null, tint = playContent, modifier = Modifier.size(22.dp))
            }
            AnimatedVisibility(
                visible = skipButton,
                enter = fadeIn(motion.fastEffects()) + expandHorizontally(motion.fastSpatial(), expandFrom = Alignment.Start),
                exit = fadeOut(motion.fastEffects()) + shrinkHorizontally(motion.fastSpatial(), shrinkTowards = Alignment.Start),
            ) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.SkipNext, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}
