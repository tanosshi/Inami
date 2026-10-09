package com.tanos.inami.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalReducedMotion
import com.tanos.inami.model.AnimationSpeed

@Composable
fun WorkflowStatusCard(
    statusKey: Any,
    icon: ImageVector,
    title: String,
    supportingText: String,
    animationSpeed: AnimationSpeed,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    indeterminateProgress: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val motion = InamiMotion(MaterialTheme.motionScheme, animationSpeed, LocalReducedMotion.current)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(motion.spatial()),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                ) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp))
                    }
                }
                AnimatedContent(
                    targetState = WorkflowStatusContent(statusKey, title, supportingText),
                    transitionSpec = {
                        fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects())
                    },
                    label = "workflow status",
                    modifier = Modifier.weight(1f),
                ) { content ->
                    Column {
                        Text(content.title, style = MaterialTheme.typography.titleLarge)
                        Text(
                            content.supportingText,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(content = actions)
            }
            if (progress != null || indeterminateProgress) {
                Spacer(Modifier.height(16.dp))
                if (indeterminateProgress) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(
                        progress = { progress?.coerceIn(0f, 1f) ?: 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
fun WorkflowSection(
    title: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(InamiMotion(MaterialTheme.motionScheme, animationSpeed, LocalReducedMotion.current).spatial()),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            supportingText?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

private data class WorkflowStatusContent(
    val key: Any,
    val title: String,
    val supportingText: String,
)
