package com.tanos.inami.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.designsystem.util.fontScaledHeight
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.TabIndicatorStyle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/** Draws a tab's icon: [fill] runs from 0 (outlined) to 1 (filled) as the tab becomes the selected one. */
typealias TopTabIcon = @Composable (
    index: Int,
    interactionSource: InteractionSource,
    tint: ColorProducer,
    fill: () -> Float,
    modifier: Modifier,
) -> Unit

/** The tabs above the pages. Only [TabIndicatorStyle.CONNECTED] shows an [icon], when every tab has room for one. */
@Composable
fun InamiSwipeLinkedTabRow(
    labels: List<String>,
    pagerState: PagerState,
    selectedIndex: Int,
    indicatorStyle: TabIndicatorStyle,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icon: TopTabIcon? = null,
) {
    if (labels.isEmpty()) return

    when (indicatorStyle) {
        TabIndicatorStyle.CONNECTED -> ConnectedTabRow(labels, pagerState, selectedIndex, onTabClick, modifier, icon)
        TabIndicatorStyle.HEADLINE -> HeadlineTabRow(labels, pagerState, selectedIndex, onTabClick, modifier)
        TabIndicatorStyle.UNDERLINE, TabIndicatorStyle.PILL ->
            SlidingIndicatorTabRow(labels, pagerState, selectedIndex, filled = indicatorStyle == TabIndicatorStyle.PILL, onTabClick, modifier)
    }
}

/** Equally wide tabs with one indicator that slides between them: a pill behind the label or a bar under it. */
@Composable
private fun SlidingIndicatorTabRow(
    labels: List<String>,
    pagerState: PagerState,
    selectedIndex: Int,
    filled: Boolean,
    onTabClick: (Int) -> Unit,
    modifier: Modifier,
) {
    val scrollState = rememberScrollState()
    val motion = InamiMotion.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(fontScaledHeight(if (filled) 52.dp else 48.dp, TabLabelText))
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.CenterStart,
    ) {
        val unconstrainedTabWidth = maxWidth / labels.size.coerceAtMost(PreferredVisibleTopNavigationTabs)
        // The row scrolls, so with large text the tabs grow instead of cutting their names.
        val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val tabWidth = unconstrainedTabWidth.coerceIn(
            MinimumTopNavigationTabWidth * textScale,
            MaximumTopNavigationTabWidth * textScale,
        )
        val tabsWidth = tabWidth * labels.size
        val contentWidth = tabsWidth.coerceAtLeast(maxWidth)
        val tabsStartOffset = (contentWidth - tabsWidth) / 2
        val indicatorInset = 6.dp
        // Read in placement only; reading it in composition recomposes every tab each swipe frame.
        val lastIndex = labels.lastIndex.toFloat()
        fun pagerPosition() = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, lastIndex)
        val density = LocalDensity.current
        val tabWidthPx = with(density) { tabWidth.roundToPx() }
        val tabsStartOffsetPx = with(density) { tabsStartOffset.roundToPx() }
        val viewportWidthPx = constraints.maxWidth

        LaunchedEffect(pagerState, labels.size, tabWidthPx, tabsStartOffsetPx, viewportWidthPx) {
            snapshotFlow { pagerState.currentPage to scrollState.maxValue }
                .distinctUntilChanged()
                .collectLatest { (page, maxScrollValue) ->
                    val target = topNavigationScrollTarget(
                        tabIndex = page,
                        tabWidthPx = tabWidthPx,
                        tabsStartOffsetPx = tabsStartOffsetPx,
                        viewportWidthPx = viewportWidthPx,
                        scrollValue = scrollState.value,
                        maxScrollValue = maxScrollValue,
                    )
                    if (target != null && target != scrollState.value) {
                        scrollState.animateScrollTo(
                            value = target,
                            animationSpec = motion.spatial(),
                        )
                    }
                }
        }

        Box(Modifier.fillMaxSize().horizontalScroll(scrollState)) {
            Box(Modifier.width(contentWidth).fillMaxSize()) {
                if (filled) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .offset {
                                IntOffset(x = (tabsStartOffset + tabWidth * pagerPosition() + indicatorInset).roundToPx(), y = 0)
                            }
                            .width(tabWidth - indicatorInset * 2)
                            .height(fontScaledHeight(36.dp, TabLabelText))
                            .background(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = partShape(CornerPart.FLOATING_BAR),
                            ),
                    )
                } else {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .offset {
                                IntOffset(
                                    x = (tabsStartOffset + tabWidth * (pagerPosition() + 0.5f) - 12.dp).roundToPx(),
                                    y = (-4).dp.roundToPx(),
                                )
                            }
                            .width(24.dp)
                            .height(3.dp)
                            .background(
                                color = MaterialTheme.colorScheme.primary,
                                shape = partShape(CornerPart.FLOATING_BAR),
                            ),
                    )
                }

                Row(Modifier.fillMaxSize()) {
                    if (tabsStartOffset > 0.dp) Spacer(Modifier.width(tabsStartOffset))
                    labels.forEachIndexed { index, label ->
                        Tab(
                            selected = index == selectedIndex,
                            onClick = { onTabClick(index) },
                            modifier = Modifier
                                .testTag("tab_" + label.lowercase())
                                .width(tabWidth)
                                .fillMaxHeight()
                                .clip(cardShapes.large),
                            selectedContentColor = if (filled) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            text = {
                                Text(
                                    label,
                                    style = if (index == selectedIndex) {
                                        MaterialTheme.typography.titleSmallEmphasized
                                    } else {
                                        MaterialTheme.typography.titleSmall
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Scroll value that brings tab [tabIndex] of equally wide tabs back into view, or null while it is comfortably visible. */
fun topNavigationScrollTarget(
    tabIndex: Int,
    tabWidthPx: Int,
    tabsStartOffsetPx: Int,
    viewportWidthPx: Int,
    scrollValue: Int,
    maxScrollValue: Int,
): Int? = tabScrollTarget(tabsStartOffsetPx + tabIndex * tabWidthPx, tabWidthPx, viewportWidthPx, scrollValue, maxScrollValue)

internal fun tabScrollTarget(tabStart: Int, tabWidth: Int, viewportWidth: Int, scrollValue: Int, maxScrollValue: Int): Int? {
    if (tabWidth <= 0 || viewportWidth <= 0 || maxScrollValue <= 0) return null

    val revealInset = (tabWidth / 2).coerceAtMost(viewportWidth / 4)
    val safeStart = scrollValue + revealInset
    val safeEnd = scrollValue + viewportWidth - revealInset
    if (tabStart >= safeStart && tabStart + tabWidth <= safeEnd) return null

    return (tabStart + tabWidth / 2 - viewportWidth / 2).coerceIn(0, maxScrollValue)
}

internal val TabLabelText = 20.sp
private val MinimumTopNavigationTabWidth = 88.dp
private val MaximumTopNavigationTabWidth = 144.dp
private const val PreferredVisibleTopNavigationTabs = 4
