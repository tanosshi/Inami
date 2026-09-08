package com.tanos.inami.feature.streaming.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

enum class SearchFilter(val label: String) {
    All("All"),
    Songs("Songs"),
    Artists("Artists"),
    Library("Library"),
    Soulseek("Soulseek"),
    SoundCloud("SoundCloud"),
    YouTubeMusic("YTM"),
}

@Composable
fun InamiSearchPresentation(
    query: String,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onOpenDownloads: (() -> Unit)?,
    filters: List<SearchFilter>,
    modifier: Modifier = Modifier,
    activityStatus: String? = null,
    downloadActivityStatus: String? = null,
    activeFilter: SearchFilter? = null,
    onFilterChange: ((SearchFilter) -> Unit)? = null,
    resultContent: @Composable (SearchFilter) -> Unit,
) {
    var rememberedFilter by remember { mutableStateOf(SearchFilter.All) }
    val selectedFilter = activeFilter ?: rememberedFilter
    val selectFilter: (SearchFilter) -> Unit = { rememberedFilter = it; onFilterChange?.invoke(it) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // Present the search field before focus/IME work on either platform.
        androidx.compose.runtime.withFrameNanos { }
        focusRequester.requestFocus()
    }
    LaunchedEffect(filters, selectedFilter) {
        if (selectedFilter !in filters) selectFilter(filters.firstOrNull() ?: SearchFilter.All)
    }
    val searchTrailingIcon: (@Composable () -> Unit)? = when {
        query.isNotEmpty() -> {{
            IconButton(onClick = onClearQuery) {
                Icon(Icons.Filled.Close, contentDescription = "Clear search")
            }
        }}
        onOpenDownloads != null -> {{
            IconButton(onClick = onOpenDownloads) {
                Icon(Icons.Filled.Download, contentDescription = "Open downloads")
            }
        }}
        else -> null
    }

    Column(
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search for tracks, artists etc.") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = searchTrailingIcon,
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .onFocusChanged { if (it.isFocused) com.tanos.inami.platform.traceInteraction("search-focused") }
                .focusRequester(focusRequester),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
            ),
        )
        SearchFilters(selectedFilter, selectFilter, filters)
        activityStatus?.let { ActionStatusText(it) }
        downloadActivityStatus?.let { ActionStatusText(it) }
        Box(Modifier.weight(1f)) {
            AnimatedContent(
                // Query changes update the rows in place.  Only changing a category should
                // transition the result surface.
                targetState = selectedFilter,
                transitionSpec = {
                    val direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    (fadeIn(tween(170, delayMillis = 35)) +
                        slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { direction * it / 10 })
                        .togetherWith(
                            fadeOut(tween(120)) +
                                slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { -direction * it / 12 },
                        )
                },
                contentKey = { it },
                label = "search category results",
                modifier = Modifier.fillMaxSize(),
            ) { filter -> resultContent(filter) }
        }
    }
}

@Composable
private fun SearchFilters(
    selected: SearchFilter,
    onSelected: (SearchFilter) -> Unit,
    filters: List<SearchFilter>,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(filters, key = SearchFilter::name, contentType = { "search-filter" }) { filter ->
            val isSelected = selected == filter
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                animationSpec = tween(180, easing = FastOutSlowInEasing),
                label = "${filter.label} chip color",
            )
            val labelColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(180, easing = FastOutSlowInEasing),
                label = "${filter.label} chip label color",
            )
            val scale by animateFloatAsState(
                targetValue = if (isSelected) 1f else 0.97f,
                animationSpec = tween(180, easing = FastOutSlowInEasing),
                label = "${filter.label} chip scale",
            )
            FilterChip(
                selected = isSelected,
                onClick = { onSelected(filter) },
                label = { Text(filter.label) },
                modifier = Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
                shape = RoundedCornerShape(32.dp),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = containerColor,
                    labelColor = labelColor,
                    selectedContainerColor = containerColor,
                    selectedLabelColor = labelColor,
                ),
            )
        }
    }
}

@Composable
private fun ActionStatusText(status: String) {
    Text(
        text = status,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    )
}
