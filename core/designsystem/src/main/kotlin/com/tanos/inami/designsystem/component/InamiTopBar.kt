package com.tanos.inami.designsystem.component

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.tanos.inami.designsystem.LocalHapticController

/**
 * The app's small top app bar. With a [subtitle] it becomes the M3 Expressive flexible small bar
 * (title over subtitle); the navigation icon morphs on press and names itself in a tooltip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InamiTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onNavigateUp: (() -> Unit)? = null,
    navigationIcon: ImageVector = Icons.AutoMirrored.Filled.ArrowBack,
    navigationLabel: String = "Navigate up",
    scrollBehavior: TopAppBarScrollBehavior? = null,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    actions: @Composable RowScope.() -> Unit = {},
) {
    if (subtitle == null) {
        InamiTopBar(
            title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = modifier,
            onNavigateUp = onNavigateUp,
            navigationIcon = navigationIcon,
            navigationLabel = navigationLabel,
            scrollBehavior = scrollBehavior,
            colors = colors,
            actions = actions,
        )
        return
    }
    TopAppBar(
        title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        subtitle = { Text(text = subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier,
        navigationIcon = { NavigationButton(onNavigateUp, navigationIcon, navigationLabel) },
        actions = actions,
        titleHorizontalAlignment = Alignment.Start,
        colors = colors,
        scrollBehavior = scrollBehavior,
    )
}

/** Same bar with any title content, e.g. a chip that replaces the screen name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InamiTopBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateUp: (() -> Unit)? = null,
    navigationIcon: ImageVector = Icons.AutoMirrored.Filled.ArrowBack,
    navigationLabel: String = "Navigate up",
    scrollBehavior: TopAppBarScrollBehavior? = null,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = title,
        modifier = modifier,
        navigationIcon = { NavigationButton(onNavigateUp, navigationIcon, navigationLabel) },
        actions = actions,
        colors = colors,
        scrollBehavior = scrollBehavior,
    )
}

@Composable
private fun NavigationButton(onNavigateUp: (() -> Unit)?, icon: ImageVector, label: String) {
    if (onNavigateUp == null) return
    val haptic = LocalHapticController.current
    InamiTooltip(label) {
        IconButton(onClick = { haptic.quickClick(); onNavigateUp() }, shapes = IconButtonDefaults.shapes()) {
            Icon(imageVector = icon, contentDescription = label)
        }
    }
}
