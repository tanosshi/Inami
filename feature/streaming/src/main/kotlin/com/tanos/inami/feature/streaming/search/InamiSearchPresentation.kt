package com.tanos.inami.feature.streaming.search

import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.floor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue

enum class SearchFilter(val label: String) {
    All("All"),
    Library("Library"),
    Artists("Artists"),
    Soulseek("Soulseek"),
    SoundCloud("SoundCloud"),
    YouTubeMusic("YouTube Music"),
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
    onSubmit: () -> Unit = {},
    resultContent: @Composable (filter: SearchFilter, applyQuery: (String) -> Unit) -> Unit,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    var rememberedFilter by rememberSaveable { mutableStateOf(SearchFilter.All) }
    val selectedFilter = activeFilter ?: rememberedFilter
    val selectFilter: (SearchFilter) -> Unit = { rememberedFilter = it; onFilterChange?.invoke(it) }
    val currentSelectFilter by rememberUpdatedState(selectFilter)
    val currentFilters by rememberUpdatedState(filters)
    val pagerState = rememberPagerState(initialPage = filters.indexOf(selectedFilter).coerceAtLeast(0)) {
        filters.size
    }
    val isDragged by pagerState.interactionSource.collectIsDraggedAsState()
    val focusRequester = remember { FocusRequester() }
    var fieldValue by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    LaunchedEffect(query, fieldValue.text) {
        if (fieldValue.text == query) return@LaunchedEffect
        // The query echoes back a frame after typing; only adopt it once it stops lagging behind.
        delay(QUERY_RESYNC_DELAY_MS)
        fieldValue = TextFieldValue(query, TextRange(query.length))
    }
    val applyQuery: (String) -> Unit = remember(onQueryChange) {
        { value ->
            fieldValue = TextFieldValue(value, TextRange(value.length))
            onQueryChange(value)
            focusRequester.requestFocus()
        }
    }
    LaunchedEffect(Unit) {
        // Present the search field before focus/IME work on either platform.
        androidx.compose.runtime.withFrameNanos { }
        focusRequester.requestFocus()
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.drop(1).collect { page ->
            currentFilters.getOrNull(page)?.let(currentSelectFilter)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.drop(1).collect {
            if (isDragged) haptic.pillTabSwitch()
        }
    }
    LaunchedEffect(filters, selectedFilter) {
        if (selectedFilter !in filters) {
            selectFilter(filters.firstOrNull() ?: SearchFilter.All)
            return@LaunchedEffect
        }
        val index = filters.indexOf(selectedFilter)
        if (index != pagerState.settledPage && !pagerState.isScrollInProgress) pagerState.scrollToPage(index)
    }
    val searchTrailingIcon: (@Composable () -> Unit)? = when {
        query.isNotEmpty() -> {{
            IconButton(
                onClick = {
                    fieldValue = TextFieldValue()
                    onClearQuery()
                },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Clear search")
            }
        }}
        onOpenDownloads != null -> {{
            IconButton(onClick = onOpenDownloads, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.Download, contentDescription = "Open downloads")
            }
        }}
        else -> null
    }

    Column(
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = fieldValue,
            onValueChange = { value ->
                fieldValue = value
                if (value.text != query) onQueryChange(value.text)
            },
            placeholder = { Text("Search for tracks, artists etc.") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = searchTrailingIcon,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .focusRequester(focusRequester),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
            ),
        )
        SearchFilters(
            pagerState = pagerState,
            filters = filters,
            onSelected = { index ->
                scope.launch { pagerState.animateScrollToPage(index, animationSpec = motion.spatial()) }
            },
        )
        activityStatus?.let { ActionStatusText(it) }
        downloadActivityStatus?.let { ActionStatusText(it) }
        HorizontalPager(
            state = pagerState,
            key = { page -> filters.getOrNull(page) ?: page },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            filters.getOrNull(page)?.let { filter -> resultContent(filter, applyQuery) }
        }
    }
}

@Composable
private fun SearchFilters(
    pagerState: PagerState,
    filters: List<SearchFilter>,
    onSelected: (Int) -> Unit,
) {
    val haptic = LocalHapticController.current
    val listState = rememberLazyListState()
    val indicatorColor = MaterialTheme.colorScheme.primaryContainer
    LaunchedEffect(pagerState, listState) {
        snapshotFlow { pagerState.targetPage }.collectLatest { page ->
            val layout = listState.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.index == page }
            val fullyVisible = item != null &&
                item.offset >= layout.viewportStartOffset + layout.beforeContentPadding &&
                item.offset + item.size <= layout.viewportEndOffset - layout.afterContentPadding
            if (!fullyVisible) listState.animateScrollToItem((page - 1).coerceAtLeast(0))
        }
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.drawBehind {
            val items = listState.layoutInfo.visibleItemsInfo
            if (items.isEmpty() || filters.isEmpty()) return@drawBehind
            val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .coerceIn(0f, filters.lastIndex.toFloat())
            val fromIndex = floor(position).toInt()
            val fraction = position - fromIndex
            val from = items.firstOrNull { it.index == fromIndex }
            val to = items.firstOrNull { it.index == fromIndex + 1 } ?: from
            val start = from ?: to ?: return@drawBehind
            val end = to ?: start
            val viewportStart = listState.layoutInfo.viewportStartOffset
            val left = start.offset + (end.offset - start.offset) * fraction - viewportStart
            val width = start.size + (end.size - start.size) * fraction
            val height = SearchChipHeight.toPx()
            drawRoundRect(
                color = indicatorColor,
                topLeft = Offset(left, (size.height - height) / 2f),
                size = Size(width, height),
                cornerRadius = CornerRadius(height / 2f),
            )
        },
    ) {
        itemsIndexed(filters, key = { _, filter -> filter.name }, contentType = { _, _ -> "search-filter" }) {
                index, filter ->
            val isSelected = pagerState.currentPage == index
            val labelColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = InamiMotion.current.effects(),
                label = "${filter.label} chip label color",
            )
            val scale by animateFloatAsState(
                targetValue = if (isSelected) 1f else 0.97f,
                animationSpec = InamiMotion.current.spatial(),
                label = "${filter.label} chip scale",
            )
            FilterChip(
                selected = isSelected,
                onClick = {
                    if (!isSelected) haptic.pillTabSwitch()
                    onSelected(index)
                },
                label = { Text(filter.label) },
                modifier = Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
                shape = RoundedCornerShape(32.dp),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = Color.Transparent,
                    labelColor = labelColor,
                    selectedContainerColor = Color.Transparent,
                    selectedLabelColor = labelColor,
                ),
            )
        }
    }
}

private val SearchChipHeight = 32.dp
private const val QUERY_RESYNC_DELAY_MS = 250L

@Composable
private fun ActionStatusText(status: String) {
    Text(
        text = status,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    )
}
