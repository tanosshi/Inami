package com.tanos.inami.feature.shell.uipresets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import com.tanos.inami.designsystem.component.ArtworkImage

@androidx.compose.runtime.Composable
fun PlaylistArtworkCollage(
    artworkUris: List<String>,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    val covers = artworkUris.filter { it.isNotBlank() }.distinct().take(4)
    Box(modifier = modifier.clip(shape)) {
        when {
            covers.size < 2 -> ArtworkImage(
                model = covers.firstOrNull(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
            covers.size < 4 -> Row(Modifier.fillMaxSize()) {
                covers.forEach { uri ->
                    ArtworkImage(
                        model = uri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().weight(1f),
                    )
                }
            }
            else -> Column(Modifier.fillMaxSize()) {
                covers.chunked(2).forEach { rowCovers ->
                    Row(Modifier.weight(1f)) {
                        rowCovers.forEach { uri ->
                            ArtworkImage(
                                model = uri,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize().weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}
