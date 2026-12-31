package com.tanos.inami.feature.shell

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.CommentDates
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.predictiveBack
import com.tanos.inami.designsystem.component.rememberPredictiveBack
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.health.rememberFeatureStatus
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.util.keyedUniquely
import com.tanos.inami.feature.shell.uipresets.YtmCommentsViewModel
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.needs

/** Leftover upward scroll made the sheet spring past its anchor and show an empty band under the list. */
private object KeepSheetAnchored : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (available.y < 0f) available.copy(x = 0f) else Offset.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        if (available.y < 0f) available.copy(x = 0f) else Velocity.Zero
}

/** [RANDOM] keeps rows where they are and appends later pages below, so paging never reshuffles the list. */
private enum class CommentOrder(val label: String) { NEWEST("Newest"), OLDEST("Oldest"), RANDOM("Random") }

/** Not unique: one person can leave the same words on a song twice. */
private fun EnrichedComment.contentKey(): String = "$provider|$user|$date|${text.hashCode()}"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DefaultCommentsOverlay(
    onBack: () -> Unit,
    allowNetworkFetch: Boolean = true,
    showProfilePictures: Boolean = true,
    commentsViewModel: YtmCommentsViewModel = hiltViewModel(),
    playerViewModel: PlayerBarViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val backPreview = rememberPredictiveBack(onBack = onBack)
    val commentsState by commentsViewModel.state.collectAsStateWithLifecycle()
    val playbackState by playerViewModel.state.collectAsStateWithLifecycle()
    val song = playbackState.currentSong

    LaunchedEffect(song?.id, allowNetworkFetch) {
        if (allowNetworkFetch) commentsViewModel.load(song?.id, song?.artist, song?.title, song?.streamSourceUrl)
    }

    val health = LocalFeatureHealth.current
    val featureStatus by rememberFeatureStatus(FeatureId.COMMENTS)
    val noSource = featureStatus?.needs?.isNotEmpty() == true
    var hadNoSource by remember { mutableStateOf(false) }
    LaunchedEffect(noSource) {
        if (hadNoSource && !noSource && allowNetworkFetch) commentsViewModel.retry()
        hadNoSource = noSource
    }

    var provider by rememberSaveable(song?.id) { mutableStateOf<String?>(null) }
    var momentsOnly by rememberSaveable(song?.id) { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(CommentOrder.NEWEST) }
    // Row order frozen when paging switched to RANDOM; anything not in it is appended in arrival order.
    var pinnedKeys by rememberSaveable(song?.id) { mutableStateOf<List<String>>(emptyList()) }
    // Bumped only by the user's own filter changes, so the automatic switch to RANDOM keeps the scroll position.
    var scrollResetKey by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(song?.id) {
        if (order == CommentOrder.RANDOM && pinnedKeys.isEmpty()) order = CommentOrder.NEWEST
    }
    val comments = commentsState.comments
    val providers = remember(comments) {
        comments.groupingBy { it.provider }.eachCount().entries
            .filter { it.key.isNotBlank() }
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }
    val momentCount = remember(comments) { comments.count { it.streamPositionMs != null } }
    val keyedComments = remember(comments) { comments.keyedUniquely { it.contentKey() } }
    val visible = remember(keyedComments, provider, momentsOnly, order, pinnedKeys) {
        keyedComments.asSequence()
            .filter { provider == null || it.value.provider == provider }
            .filter { !momentsOnly || it.value.streamPositionMs != null }
            .toList()
            .let { list ->
                when {
                    momentsOnly -> list.sortedBy { it.value.streamPositionMs }
                    order == CommentOrder.OLDEST -> list.sortedBy { it.value.date }
                    order == CommentOrder.RANDOM -> {
                        val position = pinnedKeys.withIndex().associate { (index, key) -> key to index }
                        val (pinned, appended) = list.partition { it.key in position }
                        pinned.sortedBy { position.getValue(it.key) } + appended
                    }
                    else -> list.sortedByDescending { it.value.date }
                }
            }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(provider, momentsOnly, scrollResetKey) { listState.scrollToItem(0) }

    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible >= info.totalItemsCount - 6
        }
    }
    // Behind a filter a new part can add no row, and the end stays in view: a few more parts follow, then only on request.
    var partsWithoutScroll by remember(song?.id, provider, momentsOnly) { mutableIntStateOf(0) }
    LaunchedEffect(nearEnd) { if (!nearEnd) partsWithoutScroll = 0 }
    val canLoadMore = commentsState.hasMore && !commentsState.loading && !commentsState.loadingMore
    LaunchedEffect(nearEnd, canLoadMore, provider, momentsOnly) {
        if (!nearEnd || !canLoadMore || commentsState.moreFailed || partsWithoutScroll >= MAX_PARTS_WITHOUT_SCROLL) return@LaunchedEffect
        // The rows that just arrived count only once they are laid out.
        withFrameNanos { }
        if (nearEnd) {
            partsWithoutScroll++
            if (!momentsOnly && order != CommentOrder.RANDOM) {
                pinnedKeys = visible.map { it.key }
                order = CommentOrder.RANDOM
            }
            commentsViewModel.loadMore()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.92f)
            .predictiveBack(backPreview)
            .nestedScroll(KeepSheetAnchored),
    ) {
        BottomSheetDefaults.DragHandle(modifier = Modifier.align(Alignment.CenterHorizontally))
        CommentsHeader(
            artwork = song?.artworkUri,
            title = song?.title,
            artist = song?.artist,
            count = comments.size,
            onClose = { haptic.quickClick(); onBack() },
        )
        AnimatedVisibility(
            visible = comments.isNotEmpty(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            CommentFilters(
                providers = providers,
                total = comments.size,
                selected = provider,
                onSelect = { haptic.pillTabSwitch(); provider = it },
                momentCount = momentCount,
                momentsOnly = momentsOnly,
                onMomentsChange = { haptic.toggleSwitch(); momentsOnly = it },
                order = order,
                onOrderChange = {
                    haptic.quickClick()
                    order = it
                    pinnedKeys = emptyList()
                    scrollResetKey++
                },
            )
        }
        AnimatedVisibility(visible = commentsState.loading && comments.isNotEmpty()) {
            LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp))
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                !allowNetworkFetch && comments.isEmpty() -> InamiEmptyState(
                    message = "Offline mode is on",
                    hint = "Comments load again once you're back online.",
                    icon = Icons.Outlined.WifiOff,
                )
                comments.isEmpty() && noSource -> InamiEmptyState(
                    message = "No comment source yet",
                    hint = "Pick where comments should come from.",
                    icon = Icons.Outlined.Forum,
                    actionLabel = "Choose sources",
                    onAction = { haptic.quickClick(); health.fix(FeatureId.COMMENTS) },
                )
                comments.isEmpty() && commentsState.loading -> LoadingComments()
                comments.isEmpty() && commentsState.error != null -> InamiErrorState(
                    message = commentsState.error ?: "Couldn't load comments",
                    actionLabel = "Try again",
                    onAction = commentsViewModel::retry,
                )
                comments.isEmpty() -> InamiEmptyState(
                    message = if (song == null) "Nothing is playing" else "No comments yet",
                    hint = song?.let { "None of your comment sources have anything for this song." },
                    icon = Icons.Outlined.Forum,
                    actionLabel = song?.let { "Look again" },
                    onAction = commentsViewModel::retry,
                )
                visible.isEmpty() -> InamiEmptyState(
                    message = "Nothing matches",
                    hint = "Try another source or show every comment.",
                    icon = Icons.Outlined.Forum,
                    actionLabel = "Show all",
                    onAction = { provider = null; momentsOnly = false },
                    compact = true,
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
                ) {
                    itemsIndexed(
                        items = visible,
                        key = { _, keyed -> keyed.key },
                        contentType = { _, _ -> "comment" },
                    ) { index, keyed ->
                        CommentRow(
                            comment = keyed.value,
                            index = index,
                            count = visible.size,
                            showProfilePicture = showProfilePictures,
                            onTimestampClick = { haptic.quickClick(); playerViewModel.seekTo(it) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    if (canLoadMore && (commentsState.moreFailed || partsWithoutScroll >= MAX_PARTS_WITHOUT_SCROLL)) {
                        item(key = "load-more", contentType = "load-more") {
                            LoadMoreComments(
                                failed = commentsState.moreFailed,
                                onLoad = {
                                    haptic.quickClick()
                                    partsWithoutScroll = 0
                                    commentsViewModel.loadMore()
                                },
                            )
                        }
                    }
                    if (commentsState.loadingMore) {
                        item(key = "loading-more", contentType = "loading-more") {
                            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                LoadingIndicator(Modifier.size(48.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val MAX_PARTS_WITHOUT_SCROLL = 3

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadMoreComments(failed: Boolean, onLoad: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (failed) {
            Text(
                "Couldn't load more comments",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FilledTonalButton(onClick = onLoad, shapes = ButtonDefaults.shapes()) { Text(if (failed) "Try again" else "Load more") }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CommentsHeader(
    artwork: String?,
    title: String?,
    artist: String?,
    count: Int,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ArtworkImage(
            model = artwork,
            contentDescription = null,
            modifier = Modifier.size(52.dp),
            shape = MaterialShapes.Cookie9Sided.toShape(),
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Comments", style = MaterialTheme.typography.headlineSmallEmphasized)
                if (count > 0) {
                    Surface(shape = badgeShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = listOfNotNull(title, artist).joinToString(" • ").ifBlank { "Nothing is playing" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip("Close comments") {
            IconButton(
                onClick = onClose,
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Close comments")
            }
        }
    }
}

@Composable
private fun CommentFilters(
    providers: List<Pair<String, Int>>,
    total: Int,
    selected: String?,
    onSelect: (String?) -> Unit,
    momentCount: Int,
    momentsOnly: Boolean,
    onMomentsChange: (Boolean) -> Unit,
    order: CommentOrder,
    onOrderChange: (CommentOrder) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = !momentsOnly && order != CommentOrder.NEWEST,
            onClick = {
                onOrderChange(if (order == CommentOrder.NEWEST) CommentOrder.OLDEST else CommentOrder.NEWEST)
            },
            enabled = !momentsOnly,
            label = { Text(order.label) },
            leadingIcon = {
                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
            },
        )
        if (providers.size > 1) {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text("All $total") },
            )
            providers.forEach { (name, count) ->
                FilterChip(
                    selected = selected == name,
                    onClick = { onSelect(if (selected == name) null else name) },
                    label = { Text("$name $count") },
                )
            }
        }
        if (momentCount > 0) {
            FilterChip(
                selected = momentsOnly,
                onClick = { onMomentsChange(!momentsOnly) },
                label = { Text("Moments $momentCount") },
                leadingIcon = {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingComments() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LoadingIndicator(Modifier.size(64.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            "Looking for comments",
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CommentRow(
    comment: EnrichedComment,
    index: Int,
    count: Int,
    showProfilePicture: Boolean,
    onTimestampClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    var expanded by rememberSaveable(comment.text) { mutableStateOf(false) }
    val isLong = remember(comment.text) { comment.text.length > 280 || comment.text.count { it == '\n' } >= 5 }
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier,
        onClick = if (isLong) ({ haptic.quickClick(); expanded = !expanded }) else null,
        onClickLabel = if (expanded) "Collapse comment" else "Expand comment",
        contentPadding = PaddingValues(start = 14.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            CommentAvatar(comment, showProfilePicture)
            Column(Modifier.weight(1f).animateContentSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = comment.user,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (comment.date.isNotBlank()) {
                            Text(
                                text = CommentDates.display(comment.date),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    if (comment.provider.isNotBlank()) CommentProviderIcon(comment.provider)
                }
                RichCommentText(
                    text = comment.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    onTimestampClick = onTimestampClick,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = if (isLong && !expanded) 5 else Int.MAX_VALUE,
                )
                if (comment.streamPositionMs != null || isLong) Row(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    comment.streamPositionMs?.let { position ->
                        Text(
                            text = "at ${formatPosition(position)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.tertiaryContainer, badgeShape)
                                .clickable { onTimestampClick(position) }
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    if (isLong) {
                        Text(
                            text = if (expanded) "Show less" else "Show more",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentProviderIcon(provider: String) {
    val icon = remember(provider) { providerIconRes(provider) }
    InamiTooltip(label = provider) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = provider,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Public,
                contentDescription = provider,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@DrawableRes
private fun providerIconRes(provider: String): Int? {
    val key = provider.lowercase()
    return when {
        "youtube" in key -> R.drawable.brand_youtube
        "soundcloud" in key -> R.drawable.brand_soundcloud
        "last.fm" in key || "lastfm" in key -> R.drawable.brand_lastfm
        else -> null
    }
}

@Composable
private fun CommentAvatar(comment: EnrichedComment, showProfilePicture: Boolean) {
    if (showProfilePicture && comment.profile.isNotBlank()) {
        ArtworkImage(
            model = comment.profile,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            shape = CircleShape,
        )
    } else {
        Box(
            modifier = Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = comment.user.take(1).uppercase(),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
        }
    }
}

private fun formatPosition(ms: Long): String {
    val total = (ms / 1_000L).coerceAtLeast(0L)
    val hours = total / 3_600L
    val minutes = (total % 3_600L) / 60L
    val seconds = total % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
