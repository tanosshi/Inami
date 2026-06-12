package com.tanos.inami.feature.shell.shells

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.shell.nav.BOTTOM_NAV_ROUTES
import com.tanos.inami.feature.shell.nav.InamiNavDisplay
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.routeMeta

@Composable
fun BottomNavShell(
    backStack: TopLevelBackStack,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    miniPlayer: @Composable () -> Unit = {},
) {
    NavigationSuiteScaffold(
        modifier = modifier.fillMaxSize(),
        navigationSuiteItems = {
            BOTTOM_NAV_ROUTES.forEach { route ->
                val meta = routeMeta(route)
                item(
                    selected = backStack.topLevelRoute == route,
                    onClick = { backStack.switchTo(route) },
                    icon = { Icon(meta.icon, contentDescription = meta.label) },
                    label = { Text(meta.label) },
                )
            }
            item(
                selected = false,
                onClick = onOpenProfile,
                icon = { Icon(Icons.Filled.Person, contentDescription = "Profile") },
                label = { Text("Profile") },
            )
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                InamiNavDisplay(
                    backStack = backStack,
                    contentPadding = PaddingValues(8.dp),
                )
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                miniPlayer()
            }
        }
    }
}
