package com.tanos.inami.feature.library.playlist

import androidx.compose.ui.text.font.FontWeight

internal fun playlistTrackFontWeight(isCurrent: Boolean): FontWeight =
    if (isCurrent) FontWeight.Bold else FontWeight.Normal
