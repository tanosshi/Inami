package com.tanos.inami.feature.shell.shells

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupOuterCorner
import com.tanos.inami.feature.library.hub.LibraryHubViewModel
import com.tanos.inami.feature.library.hub.LibraryShelf
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.nav.Albums
import com.tanos.inami.feature.shell.nav.Artists
import com.tanos.inami.feature.shell.nav.Favourites
import com.tanos.inami.feature.shell.nav.Genres
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.RouteMeta
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.nav.routeMeta
import com.tanos.inami.feature.shell.settings.songinfo.grouped

private val CellHeight = 74.dp
private val CellGap = 3.dp
/** From this text size on, names no longer fit two in a row on a small phone. */
private const val SingleColumnFontScale = 1.4f
private const val MenuScrimAlpha = 0.32f

/** The name of the open page as the title, which opens and closes the list of pages. */
@Composable
internal fun NavMenuTitle(label: String, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val motion = InamiMotion.current
    val turn = animateFloatAsState(if (expanded) 180f else 0f, motion.spatial(), label = "menuChevron")
    val stateText = stringResource(if (expanded) R.string.shell_menu_open else R.string.shell_menu_closed)
    Row(
        modifier = modifier
            .testTag("nav_menu_title")
            .clip(cardShape(16.dp))
            .clickable(
                role = Role.DropdownList,
                onClickLabel = stringResource(if (expanded) R.string.shell_menu_hide else R.string.shell_menu_show),
                onClick = onToggle,
            )
            .semantics { stateDescription = stateText }
            .heightIn(min = 48.dp)
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AnimatedContent(
            targetState = label,
            modifier = Modifier.weight(1f, fill = false),
            transitionSpec = {
                (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 3 }) togetherWith
                    fadeOut(motion.fastEffects())
            },
            contentAlignment = Alignment.CenterStart,
            label = "menuTitle",
        ) { name ->
            val style = MaterialTheme.typography.headlineMediumEmphasized
            val smallest = 14f / LocalDensity.current.fontScale.coerceAtLeast(1f)
            Text(
                text = name,
                style = style,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = smallest.sp, maxFontSize = style.fontSize),
            )
        }
        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.graphicsLayer { rotationZ = turn.value })
    }
}

/** How many entries each page has. The library is only read while something shows this. */
@Composable
internal fun libraryPageCounts(): Map<LibraryShelf, Int> =
    hiltViewModel<LibraryHubViewModel>().state.collectAsStateWithLifecycle().value.counts

/** All pages as one connected grid that drops from the title over the open page. [counts] is called only while it is up. */
@Composable
internal fun NavMenuPanel(
    visible: Boolean,
    tabs: List<NavKey>,
    selectedIndex: Int,
    topPadding: Dp,
    bottomPadding: Dp,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    counts: @Composable () -> Map<LibraryShelf, Int>,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val scrim = MaterialTheme.colorScheme.scrim.copy(alpha = MenuScrimAlpha)
    Box(modifier.fillMaxSize().padding(top = topPadding)) {
        AnimatedVisibility(visible, enter = fadeIn(motion.effects()), exit = fadeOut(motion.fastEffects())) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(scrim)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = stringResource(R.string.shell_menu_hide),
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.padding(bottom = bottomPadding),
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.fastSpatial(), shrinkTowards = Alignment.Top),
        ) {
            BackHandler(enabled = visible, onBack = onDismiss)
            val pageCounts = counts()
            val columns = if (LocalDensity.current.fontScale >= SingleColumnFontScale) 1 else 2
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    // Taps between the cells stay here instead of reaching the scrim.
                    .pointerInput(Unit) {}
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(CellGap),
            ) {
                val rows = (tabs.size + columns - 1) / columns
                repeat(rows) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CellGap)) {
                        val first = row * columns
                        val lastInRow = (first + columns - 1).coerceAtMost(tabs.lastIndex)
                        for (index in first..lastInRow) {
                            key(tabs[index]) {
                                NavMenuCell(
                                    meta = routeMeta(tabs[index]),
                                    count = tabs[index].shelf?.let(pageCounts::get),
                                    selected = index == selectedIndex,
                                    top = row == 0,
                                    bottom = row == rows - 1,
                                    start = index == first,
                                    end = index == lastInRow,
                                    onClick = { onSelect(index) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavMenuCell(
    meta: RouteMeta,
    count: Int?,
    selected: Boolean,
    top: Boolean,
    bottom: Boolean,
    start: Boolean,
    end: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val container by animateColorAsState(
        if (selected) colors.primary else colors.surfaceContainerHigh,
        motion.effects(),
        label = "menuCellContainer",
    )
    val content = if (selected) colors.onPrimary else colors.onSurface
    val outer = groupOuterCorner()
    val inner by animateDpAsState(
        when {
            pressed -> groupInnerCorner(pressed = true)
            selected -> cardCorner(28.dp)
            else -> groupInnerCorner()
        },
        motion.fastSpatial(),
        label = "menuCellCorner",
    )
    val between = inner.coerceAtLeast(0.dp)
    val shape = RoundedCornerShape(
        topStart = if (top && start) outer else between,
        topEnd = if (top && end) outer else between,
        bottomEnd = if (bottom && end) outer else between,
        bottomStart = if (bottom && start) outer else between,
    )
    Row(
        modifier = modifier
            .clip(shape)
            .background(container)
            .indication(source, ripple())
            .navTab(meta, selected, enabled = true, source, onClick)
            .heightIn(min = CellHeight)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        NavTabIcon(
            meta = meta,
            selected = selected,
            interactionSource = source,
            tint = { content },
            fill = { if (selected) 1f else 0f },
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = meta.label,
                style = if (selected) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            AnimatedVisibility(
                visible = count != null,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.fastSpatial()),
            ) {
                Text(
                    text = count?.grouped().orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** The number a page can show; Home, Library and Folders have none. */
private val NavKey.shelf: LibraryShelf?
    get() = when (this) {
        Tracks -> LibraryShelf.TRACKS
        Albums -> LibraryShelf.ALBUMS
        Artists -> LibraryShelf.ARTISTS
        Playlists -> LibraryShelf.PLAYLISTS
        Genres -> LibraryShelf.GENRES
        Favourites -> LibraryShelf.FAVOURITES
        else -> null
    }
