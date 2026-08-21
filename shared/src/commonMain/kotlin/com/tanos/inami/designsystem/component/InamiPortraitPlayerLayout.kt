package com.tanos.inami.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.Song

@Composable
fun InamiPortraitPlayerLayout(
    song: Song,
    artwork: @Composable (Modifier) -> Unit,
    seekBar: @Composable () -> Unit,
    transportControls: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    oneLineLyric: @Composable BoxScope.() -> Unit = {},
    trackInfoStartActions: @Composable () -> Unit = {},
    trackInfoEndActions: @Composable () -> Unit = {},
    bottomActions: (@Composable ColumnScope.() -> Unit)? = null,
    bottomPreferredLayout: Boolean = false,
    centerTrackInfo: Boolean = false,
    showSectionSeparator: Boolean = false,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        artwork(Modifier.fillMaxWidth().weight(1f))

        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 30.dp).padding(top = 5.dp),
            contentAlignment = Alignment.BottomStart,
            content = oneLineLyric,
        )

        Spacer(Modifier.height(if (bottomPreferredLayout) 2.dp else 6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            trackInfoStartActions()
            InamiTrackInfo(
                song = song,
                modifier = Modifier.weight(1f),
                horizontalAlignment = if (centerTrackInfo) Alignment.CenterHorizontally else Alignment.Start,
                textAlign = if (centerTrackInfo) {
                    androidx.compose.ui.text.style.TextAlign.Center
                } else {
                    androidx.compose.ui.text.style.TextAlign.Start
                },
            )
            trackInfoEndActions()
        }

        if (showSectionSeparator) {
            HorizontalDivider(
                modifier = Modifier.padding(top = 10.dp),
                color = androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant,
            )
        }

        Spacer(Modifier.size(if (bottomPreferredLayout) 8.dp else 16.dp))
        seekBar()
        Spacer(Modifier.size(8.dp))
        transportControls()

        if (bottomActions != null) {
            Spacer(Modifier.height(22.dp))
            bottomActions()
            Spacer(Modifier.height(24.dp))
        } else {
            Spacer(Modifier.height(88.dp))
        }
    }
}
