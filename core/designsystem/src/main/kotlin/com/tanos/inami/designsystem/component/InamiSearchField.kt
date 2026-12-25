package com.tanos.inami.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.model.CornerPart

/**
 * A docked M3 search bar field: full pill on the search container colour, search icon leading and a
 * clear button once there is text. Use where results render in the screen itself rather than an
 * expanding search view.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InamiSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: (String) -> Unit = {},
) {
    val haptic = LocalHapticController.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = partShape(CornerPart.BUTTON),
        color = SearchBarDefaults.colors().containerColor,
        tonalElevation = SearchBarDefaults.TonalElevation,
    ) {
        SearchBarDefaults.InputField(
            query = query,
            onQueryChange = onQueryChange,
            onSearch = onSearch,
            expanded = false,
            onExpandedChange = {},
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(placeholder) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    InamiTooltip("Clear search") {
                        IconButton(onClick = { haptic.quickClick(); onQueryChange("") }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                }
            } else {
                null
            },
        )
    }
}
