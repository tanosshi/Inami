package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.provider.soulseek.share.SharePhase
import com.tanos.inami.provider.soulseek.share.ShareState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekUnlockRow(visible: Boolean, share: ShareState, sharingOn: Boolean, onShare: () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        val progress by animateFloatAsState(share.files / ShareState.MIN_SHARED_FILES.toFloat(), motion.effects(), label = "unlockRowProgress")
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = RoundedCornerShape(topStart = 4.dp, topEnd = 28.dp, bottomStart = 28.dp, bottomEnd = 28.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ShapeBadge(MaterialShapes.Square.toShape(), MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Share to unlock Soulseek", style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(
                            when {
                                !sharingOn -> "Sharing is paused. Turn it back on to use Soulseek."
                                share.phase == SharePhase.SCANNING -> "Counting your shared songs"
                                else -> "${share.files.coerceAtMost(ShareState.MIN_SHARED_FILES)} of ${ShareState.MIN_SHARED_FILES} songs " +
                                    "shared. Everyone on Soulseek gives back."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (sharingOn) {
                    LinearWavyProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
                FilledTonalButton(onClick = onShare, shapes = ButtonDefaults.shapes(), modifier = Modifier.align(Alignment.End)) {
                    Text(if (sharingOn) "Share files" else "Open sharing")
                }
            }
        }
    }
}
