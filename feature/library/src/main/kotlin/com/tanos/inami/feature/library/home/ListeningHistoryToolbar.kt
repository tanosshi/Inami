package com.tanos.inami.feature.library.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun ListeningHistoryToolbar(
    sortActive: Boolean,
    filterActive: Boolean,
    selectedDate: LocalDate?,
    randomEnabled: Boolean,
    onSortClick: () -> Unit,
    onFilterClick: () -> Unit,
    onDateClick: () -> Unit,
    onRandomClick: () -> Unit,
    dateDescription: (LocalDate) -> String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            HistoryToolbarSegment(
                icon = Icons.Filled.SwapVert,
                label = "Sort",
                description = if (sortActive) "Sort, selected" else "Sort, not selected",
                selected = sortActive,
                selectable = true,
                onClick = onSortClick,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            HistoryToolbarDivider()
            HistoryToolbarSegment(
                icon = Icons.Filled.FilterList,
                label = "Filter",
                description = if (filterActive) "Filter, selected" else "Filter, not selected",
                selected = filterActive,
                selectable = true,
                onClick = onFilterClick,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            HistoryToolbarDivider()
            HistoryToolbarSegment(
                icon = Icons.Filled.CalendarMonth,
                label = "Date",
                description = selectedDate?.let { "Date, ${dateDescription(it)}, selected" }
                    ?: "Choose date, not selected",
                selected = selectedDate != null,
                selectable = true,
                onClick = onDateClick,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            HistoryToolbarDivider()
            HistoryToolbarSegment(
                icon = Icons.Filled.Casino,
                label = "Random",
                description = "Choose random item",
                selected = false,
                selectable = false,
                enabled = randomEnabled,
                onClick = onRandomClick,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun HistoryToolbarSegment(
    icon: ImageVector,
    label: String,
    description: String,
    selected: Boolean,
    selectable: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics {
            contentDescription = description
            role = Role.Button
            if (selectable) this.selected = selected
        },
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.58f)
        } else {
            Color.Transparent
        },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

@Composable
private fun HistoryToolbarDivider() {
    Box(
        Modifier
            .width(1.dp)
            .height(28.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}
