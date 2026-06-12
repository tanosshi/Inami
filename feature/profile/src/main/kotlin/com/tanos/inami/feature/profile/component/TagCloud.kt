package com.tanos.inami.feature.profile.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.tanos.inami.model.TagWeight

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagCloud(
    tags: List<TagWeight>,
    onTagClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tags.forEach { tag ->
            TagChip(tag = tag, onClick = { onTagClick(tag.tag) })
        }
    }
}

@Composable
private fun TagChip(
    tag: TagWeight,
    onClick: () -> Unit,
) {
    val fontSize = lerp(MIN_TAG_SIZE, MAX_TAG_SIZE, tag.weight.coerceIn(0f, 1f))
    val onHeavy = tag.weight >= HEAVY_THRESHOLD
    val container =
        if (onHeavy) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh
    val content =
        if (onHeavy) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = tag.tag,
            fontSize = fontSize,
            fontWeight = if (onHeavy) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

private val MIN_TAG_SIZE = 12.sp
private val MAX_TAG_SIZE = 30.sp
private const val HEAVY_THRESHOLD = 0.6f
