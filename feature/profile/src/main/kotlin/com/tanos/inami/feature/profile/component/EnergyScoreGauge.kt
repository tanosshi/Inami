package com.tanos.inami.feature.profile.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun EnergyScoreGauge(
    energy: Int,
    mainstream: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScoreArc(
            label = "Energy",
            value = energy,
            arcColor = MaterialTheme.colorScheme.primary,
        )
        ScoreArc(
            label = "Mainstream",
            value = mainstream,
            arcColor = MaterialTheme.colorScheme.tertiary,
        )
    }
}

@Composable
private fun ScoreArc(
    label: String,
    value: Int,
    arcColor: Color,
    modifier: Modifier = Modifier,
) {
    val score = value.coerceIn(0, 100)
    val fraction by animateFloatAsState(
        targetValue = score / 100f,
        label = "score-$label",
    )
    val track = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(
        modifier = modifier
            .padding(8.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$label score"
                progressBarRangeInfo = ProgressBarRangeInfo(score / 100f, 0f..1f)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(120.dp)) {
                val stroke = Stroke(width = STROKE_WIDTH_PX, cap = StrokeCap.Round)
                val inset = STROKE_WIDTH_PX / 2f
                val arcSize = Size(size.width - STROKE_WIDTH_PX, size.height - STROKE_WIDTH_PX)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = track,
                    startAngle = START_ANGLE,
                    sweepAngle = SWEEP_ANGLE,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke,
                )
                drawArc(
                    color = arcColor,
                    startAngle = START_ANGLE,
                    sweepAngle = SWEEP_ANGLE * fraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke,
                )
            }
            Text(
                text = score.toString(),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val STROKE_WIDTH_PX = 28f
private const val START_ANGLE = 135f
private const val SWEEP_ANGLE = 270f
