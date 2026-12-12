package com.tanos.inami.feature.shell.shells

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.nav.routeMeta

@Composable
internal fun TopNavRail(
    tabs: List<NavKey>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    atEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    val edge = if (atEnd) WindowInsetsSides.End else WindowInsetsSides.Start
    WideNavigationRail(
        modifier = modifier,
        windowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Vertical + edge),
    ) {
        tabs.forEachIndexed { index, route ->
            val meta = routeMeta(route)
            WideNavigationRailItem(
                selected = index == selectedIndex,
                onClick = { if (index != selectedIndex) onSelect(index) },
                enabled = enabled,
                icon = { Icon(meta.icon, contentDescription = null) },
                label = { Text(meta.label) },
                railExpanded = false,
                modifier = Modifier.testTag("tab_" + meta.label.lowercase()),
            )
        }
    }
}
