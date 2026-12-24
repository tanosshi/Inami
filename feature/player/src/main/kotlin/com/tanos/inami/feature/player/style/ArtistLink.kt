package com.tanos.inami.feature.player.style

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.ArtistCredit

/** Takes the artist credit pressed on the player. Null in previews, where the name is plain text. */
val LocalPlayerArtistOpener = staticCompositionLocalOf<((credit: String) -> Unit)?> { null }

/** Makes the artist line of a player open its artist. The pressed area reaches past the text without moving it. */
@Composable
fun Modifier.playerArtistLink(credit: String): Modifier {
    val open = LocalPlayerArtistOpener.current ?: return this
    val names = remember(credit) { ArtistCredit.split(credit) }
    if (names.isEmpty() || names.singleOrNull()?.lowercase() in UnknownArtists) return this
    val haptic = LocalHapticController.current
    return this
        .layout { measurable, constraints ->
            val sides = LinkSidePadding.roundToPx()
            val ends = LinkEndPadding.roundToPx()
            val placeable = measurable.measure(constraints.offset(sides * 2, ends * 2))
            layout(placeable.width - sides * 2, placeable.height - ends * 2) { placeable.place(-sides, -ends) }
        }
        .clip(MaterialTheme.shapes.small)
        .clickable(
            role = Role.Button,
            onClickLabel = if (names.size > 1) "Choose an artist to open" else "Open artist",
        ) {
            haptic.quickClick()
            open(credit)
        }
        .padding(horizontal = LinkSidePadding, vertical = LinkEndPadding)
}

private val UnknownArtists = setOf("unknown", "<unknown>", "unknown artist")
private val LinkSidePadding = 8.dp
private val LinkEndPadding = 2.dp
