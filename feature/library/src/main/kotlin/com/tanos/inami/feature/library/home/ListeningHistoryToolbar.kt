package com.tanos.inami.feature.library.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Sort, filter and date sit in a connected toggle group whose checked state shows what is active;
 * pressing one opens its picker rather than flipping state. "Pick random" is a separate action.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
    val haptic = LocalHapticController.current
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            HistoryToggle(
                icon = Icons.Rounded.SwapVert,
                label = "Sort",
                description = if (sortActive) "Sort, customised" else "Sort",
                checked = sortActive,
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                onClick = onSortClick,
                modifier = Modifier.weight(1f),
            )
            HistoryToggle(
                icon = Icons.Rounded.FilterList,
                label = "Filter",
                description = if (filterActive) "Filter, active" else "Filter",
                checked = filterActive,
                shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(),
                onClick = onFilterClick,
                modifier = Modifier.weight(1f),
            )
            HistoryToggle(
                icon = Icons.Rounded.CalendarMonth,
                label = selectedDate?.format(ShortDate) ?: "Date",
                description = selectedDate?.let { "Date, ${dateDescription(it)}" } ?: "Choose date",
                checked = selectedDate != null,
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                onClick = onDateClick,
                modifier = Modifier.weight(1.15f),
            )
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalIconButton(
            onClick = {
                haptic.elasticBounce()
                onRandomClick()
            },
            enabled = randomEnabled,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = "Pick a random song" },
        ) {
            Icon(Icons.Rounded.Casino, contentDescription = null)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryToggle(
    icon: ImageVector,
    label: String,
    description: String,
    checked: Boolean,
    shapes: ToggleButtonShapes,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    ToggleButton(
        checked = checked,
        onCheckedChange = {
            haptic.quickClick()
            onClick()
        },
        shapes = shapes,
        contentPadding = PaddingValues(horizontal = 10.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description },
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

private val ShortDate: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
