package com.tanos.inami.feature.library.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.cardShapes

/**
 * Screen frame for lists opened from Home: a flexible top bar that collapses on scroll and tints once
 * content passes under it, so scrolled rows never look sliced off.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomeDetailScaffold(
    title: String,
    subtitle: String?,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val haptic = LocalHapticController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = subtitle?.let { text -> { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                navigationIcon = {
                    InamiTooltip("Navigate up") {
                        IconButton(onClick = { haptic.quickClick(); onNavigateUp() }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Navigate up")
                        }
                    }
                },
                actions = actions,
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = snackbarHost,
        content = content,
    )
}

/** Bottom padding that clears both the system bar and the shell's mini player. */
internal fun detailListPadding(scaffoldPadding: PaddingValues, shellPadding: PaddingValues): PaddingValues =
    PaddingValues(
        top = scaffoldPadding.calculateTopPadding(),
        bottom = maxOf(scaffoldPadding.calculateBottomPadding(), shellPadding.calculateBottomPadding()) + 24.dp,
    )

/** Opaque so it can be used as a sticky header without rows bleeding through. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomeGroupHeader(label: String, trailing: String?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Connected-list shape: the theme's large corners on the group's outer edges, tight corners between rows. */
@Composable
internal fun segmentShape(isFirst: Boolean, isLast: Boolean): Shape {
    val outer = cardShapes.large
    return remember(outer, isFirst, isLast) {
        val inner = CornerSize(SegmentInnerCorner)
        outer.copy(
            topStart = if (isFirst) outer.topStart else inner,
            topEnd = if (isFirst) outer.topEnd else inner,
            bottomStart = if (isLast) outer.bottomStart else inner,
            bottomEnd = if (isLast) outer.bottomEnd else inner,
        )
    }
}

internal fun segmentTopGap(isFirst: Boolean): Dp = if (isFirst) 0.dp else SegmentGap

private val SegmentInnerCorner = 4.dp
private val SegmentGap = 2.dp
