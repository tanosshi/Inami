package com.tanos.inami.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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

@Composable
fun InamiSwipeLinkedTabRow(
    labels: List<String>,
    pagerState: PagerState,
    selectedIndex: Int,
    indicatorStyle: TabIndicatorStyle,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (labels.isEmpty()) return

    val scrollState = rememberScrollState()
    val motion = InamiMotion.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(fontScaledHeight(if (indicatorStyle == TabIndicatorStyle.PILL) 52.dp else 48.dp, TabLabelText))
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
                when (indicatorStyle) {
                    TabIndicatorStyle.UNDERLINE -> Box(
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

                    TabIndicatorStyle.PILL -> Box(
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
                            selectedContentColor = when (indicatorStyle) {
                                TabIndicatorStyle.UNDERLINE -> MaterialTheme.colorScheme.primary
                                TabIndicatorStyle.PILL -> MaterialTheme.colorScheme.onSecondaryContainer
                            },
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

/** Scroll value that brings tab [tabIndex] back into view, or null while it is comfortably visible. */
fun topNavigationScrollTarget(
    tabIndex: Int,
    tabWidthPx: Int,
    tabsStartOffsetPx: Int,
    viewportWidthPx: Int,
    scrollValue: Int,
    maxScrollValue: Int,
): Int? {
    if (tabWidthPx <= 0 || viewportWidthPx <= 0 || maxScrollValue <= 0) return null

    val tabStart = tabsStartOffsetPx + tabIndex * tabWidthPx
    val tabEnd = tabStart + tabWidthPx
    val revealInset = (tabWidthPx / 2).coerceAtMost(viewportWidthPx / 4)
    val safeStart = scrollValue + revealInset
    val safeEnd = scrollValue + viewportWidthPx - revealInset
    if (tabStart >= safeStart && tabEnd <= safeEnd) return null

    return (tabStart + tabWidthPx / 2 - viewportWidthPx / 2)
        .coerceIn(0, maxScrollValue)
}

private val MinimumTopNavigationTabWidth = 88.dp
private val TabLabelText = 20.sp
private val MaximumTopNavigationTabWidth = 144.dp
private const val PreferredVisibleTopNavigationTabs = 4
