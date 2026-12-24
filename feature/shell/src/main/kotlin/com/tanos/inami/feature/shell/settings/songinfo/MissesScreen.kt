package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.SongInfoMiss
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.scrollTopFade

/** Songs that were looked up and still lack something. */
@Composable
internal fun MissesScreen(
    onOpenSong: (Long) -> Unit,
    onNavigateUp: () -> Unit,
    viewModel: SongInfoViewModel = hiltViewModel(),
) {
    val misses by viewModel.misses.collectAsStateWithLifecycle()
    val total by viewModel.missCount.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    Scaffold(
        topBar = {
            InamiTopBar(
                title = "Not found",
                subtitle = songs(total).takeIf { total > 0 },
                onNavigateUp = onNavigateUp,
                navigationLabel = "Back",
            )
        },
    ) { padding ->
        val shown = misses ?: return@Scaffold
        if (shown.isEmpty()) {
            InamiEmptyState(
                message = "Nothing is missing here",
                hint = "Songs without a result show up on this page.",
                icon = Icons.Rounded.DoneAll,
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).scrollTopFade(listState),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            ) {
                item(key = "retry") {
                    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            "Your sources didn't have everything for these songs. Tap one to fill it in yourself.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        FilledTonalButton(
                            onClick = {
                                haptic.quickClick()
                                viewModel.retryMisses()
                                onNavigateUp()
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Text("Try all again", Modifier.padding(start = ButtonDefaults.IconSpacing))
                        }
                    }
                }
                itemsIndexed(shown, key = { _, miss -> miss.song.id }) { index, miss ->
                    MissRow(
                        miss = miss,
                        index = index,
                        count = shown.size,
                        modifier = Modifier.animateItem(motion.effects(), motion.spatial(), motion.effects()),
                    ) { onOpenSong(miss.song.id) }
                }
                if (total > shown.size) {
                    item(key = "more") {
                        Text(
                            "And ${(total - shown.size).grouped()} more",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MissRow(miss: SongInfoMiss, index: Int, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier,
        onClickLabel = "Fill in yourself",
        onClick = {
            haptic.quickClick()
            onClick()
        },
    ) {
        SongCover(miss.song)
        Column(Modifier.weight(1f)) {
            Text(miss.song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                miss.describe(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
