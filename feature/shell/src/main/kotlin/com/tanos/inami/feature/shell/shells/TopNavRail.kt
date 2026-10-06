package com.tanos.inami.feature.shell.shells

import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.nav.routeMeta

/**
 * Library tabs as a navigation rail for medium and expanded windows. Replaces the swipe tab row there
 * so landscape phones and tablets get the vertical space back.
 */
@Composable
internal fun TopNavRail(
    tabs: List<NavKey>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    WideNavigationRail(modifier = modifier) {
        tabs.forEachIndexed { index, route ->
            val meta = routeMeta(route)
            WideNavigationRailItem(
                selected = index == selectedIndex,
                onClick = { if (index != selectedIndex) onSelect(index) },
                enabled = enabled,
                icon = { Icon(meta.icon, contentDescription = null) },
                label = { Text(meta.label) },
                railExpanded = false,
            )
        }
    }
}
