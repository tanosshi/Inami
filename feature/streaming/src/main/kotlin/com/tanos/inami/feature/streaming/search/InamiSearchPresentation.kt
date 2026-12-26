package com.tanos.inami.feature.streaming.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.PagerSwipeHaptics
import com.tanos.inami.designsystem.component.InamiTabPager
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.model.CornerPart
import com.tanos.inami.provider.ProviderIds
import kotlin.math.floor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Search chips; the online ones only exist when their provider is part of the build. */
enum class SearchFilter(val label: String, val providerId: String? = null) {
    All("All"),
    Library("Library"),
    Artists("Artists"),
    Playlists("Playlists", ProviderIds.YOUTUBE),
    Soulseek("Soulseek", ProviderIds.SOULSEEK),
    SoundCloud("SoundCloud", ProviderIds.SOUNDCLOUD),
    YouTubeMusic("YouTube Music", ProviderIds.YOUTUBE),
}

@Composable
fun InamiSearchPresentation(
    query: String,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onOpenDownloads: (() -> Unit)?,
    /** Names the song playing around the phone; null in builds that can't. */
    onIdentifySong: (() -> Unit)? = null,
    filters: List<SearchFilter>,
    modifier: Modifier = Modifier,
    activityStatus: String? = null,
    downloadActivityStatus: String? = null,
    activeFilter: SearchFilter? = null,
    /** Shown first, as soon as it is one of [filters]. */
    startFilter: SearchFilter = SearchFilter.All,
    onFilterChange: ((SearchFilter) -> Unit)? = null,
    onSubmit: () -> Unit = {},
    suggestions: List<String> = emptyList(),
    onSuggestionClick: (String) -> Unit = {},
    resultContent: @Composable (filter: SearchFilter, applyQuery: (String) -> Unit) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    var chosenFilter by rememberSaveable { mutableStateOf<SearchFilter?>(null) }
    val selectedFilter = activeFilter ?: chosenFilter ?: startFilter.takeIf(filters::contains) ?: SearchFilter.All
    val selectFilter: (SearchFilter) -> Unit = { chosenFilter = it; onFilterChange?.invoke(it) }
    val currentSelectFilter by rememberUpdatedState(selectFilter)
    val currentFilters by rememberUpdatedState(filters)
    val pagerState = rememberPagerState(initialPage = filters.indexOf(selectedFilter).coerceAtLeast(0)) {
        filters.size
    }
    PagerSwipeHaptics(pagerState)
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
            InamiTooltip("Clear search") {
                IconButton(
                    onClick = {
                        fieldValue = TextFieldValue()
                        onClearQuery()
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                }
            }
        }}
        onOpenDownloads != null || onIdentifySong != null -> {{
            Row {
                onIdentifySong?.let { identify ->
                    InamiTooltip("Identify a song") {
                        IconButton(
                            onClick = {
                                haptic.quickClick()
                                keyboard?.hide()
                                focusManager.clearFocus()
                                identify()
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = "Identify a song")
                        }
                    }
                }
                onOpenDownloads?.let { open ->
                    InamiTooltip("Open downloads") {
                        IconButton(onClick = open, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Download, contentDescription = "Open downloads")
                        }
                    }
                }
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
            shape = partShape(CornerPart.BUTTON),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .heightIn(min = SearchBarDefaults.InputFieldHeight)
                .focusRequester(focusRequester),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SearchBarDefaults.colors().containerColor,
                unfocusedContainerColor = SearchBarDefaults.colors().containerColor,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
            ),
        )
        SearchSuggestions(
            suggestions = suggestions,
            query = query,
            onClick = { suggestion ->
                haptic.quickClick()
                fieldValue = TextFieldValue(suggestion, TextRange(suggestion.length))
                keyboard?.hide()
                focusManager.clearFocus()
                onSuggestionClick(suggestion)
            },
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
        InamiTabPager(
            state = pagerState,
            key = { page -> filters.getOrNull(page) ?: page },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            filters.getOrNull(page)?.let { filter -> resultContent(filter, applyQuery) }
        }
    }
}

/** Completions under the field; the part already typed stays plain and the rest is bold, so the new words stand out. */
@Composable
private fun SearchSuggestions(suggestions: List<String>, query: String, onClick: (String) -> Unit) {
    val motion = InamiMotion.current
    var shown by remember { mutableStateOf(suggestions) }
    if (suggestions.isNotEmpty()) shown = suggestions
    AnimatedVisibility(
        visible = suggestions.isNotEmpty() && query.isNotBlank(),
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            shown.forEachIndexed { index, suggestion ->
                SegmentedListItem(
                    index = index,
                    count = shown.size,
                    onClick = { onClick(suggestion) },
                    onClickLabel = "Search for $suggestion",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = suggestionText(suggestion, query),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.CallMade,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = -90f },
                    )
                }
            }
        }
    }
}

private fun suggestionText(suggestion: String, query: String): AnnotatedString {
    val typed = query.trim()
    val prefix = typed.isNotEmpty() && suggestion.startsWith(typed, ignoreCase = true)
    return buildAnnotatedString {
        if (prefix) {
            append(suggestion.substring(0, typed.length))
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(suggestion.substring(typed.length)) }
        } else {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(suggestion) }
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
                shape = cardShapes.extraLargeIncreased,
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
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}
