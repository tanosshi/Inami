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
    val haptic = LocalHapticController.current
    val titleContent: @Composable () -> Unit = {
        Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val navigation: @Composable () -> Unit = {
        if (onNavigateUp != null) {
            InamiTooltip(navigationLabel) {
                IconButton(onClick = { haptic.quickClick(); onNavigateUp() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(imageVector = navigationIcon, contentDescription = navigationLabel)
                }
            }
        }
    }
    if (subtitle == null) {
        TopAppBar(
            title = titleContent,
            modifier = modifier,
            navigationIcon = navigation,
            actions = actions,
            colors = colors,
            scrollBehavior = scrollBehavior,
        )
    } else {
        TopAppBar(
            title = titleContent,
            subtitle = { Text(text = subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = modifier,
            navigationIcon = navigation,
            actions = actions,
            titleHorizontalAlignment = Alignment.Start,
            colors = colors,
            scrollBehavior = scrollBehavior,
        )
    }
}
