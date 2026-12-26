package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.QualityBadgePosition

/** The cover and, beside it, one tile for every button placed next to the title. */
@Composable
internal fun BlocksPicture(modifier: Modifier) {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val tiles = look.besideTitle
    val corner = RoundedCornerShape(cardCorner(32.dp))
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
        val cover: @Composable () -> Unit = {
            LookCover(Modifier.weight(CoverWeight).fillMaxHeight()) {
                shape = corner
                clip = true
                translationX = look.swipe.offset.value * 0.5f
            }
        }
        val column: @Composable () -> Unit = {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(TileGap)) {
                tiles.forEachIndexed { index, action ->
                    LookAction(
                        action = action,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        colors = when (index) {
                            0 -> colors.highlight
                            1 -> colors.side
                            else -> colors.tile
                        },
                        // The first tile is the odd one out: round among the squares.
                        startCorner = if (index == 0) RoundCorner else 28.dp,
                        glyph = 32.dp,
                    )
                }
            }
        }
        if (look.style.mirrored && tiles.isNotEmpty()) column()
        cover()
        if (!look.style.mirrored && tiles.isNotEmpty()) column()
    }
}

@Composable
internal fun BlocksTitle() {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    LookSurface(colors.card, cardCorner(32.dp), Modifier.fillMaxWidth()) {
        InkOn(colors.card) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .reportPlayerRegion(PlayerPreviewTarget.DETAILS)
                    .padding(horizontal = 24.dp, vertical = 16.dp * look.controlScale.coerceAtMost(1.1f)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = if (look.model.centerTrackInfo) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    LyricLine(LyricLinePosition.ABOVE_TITLE)
                    LookTitle(look.song, look.model.style, TitleStep.LARGE, centered = look.model.centerTrackInfo)
                    LookArtist(look.song, Modifier.padding(top = 4.dp), MaterialTheme.typography.titleLarge)
                    look.slots.qualityBadge(QualityBadgePosition.TRACK_INFO)
                }
                TrailingExtras()
            }
        }
    }
}

@Composable
internal fun BlocksProgress() {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val height = look.controlHeight(96.dp)
    val corner = cardCorner(28.dp)
    val time: @Composable () -> Unit = {
        LookSurface(colors.tile, corner, Modifier.width(120.dp).height(height)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ElapsedText(look.seek, MaterialTheme.typography.headlineMediumEmphasized, remaining = look.model.style.remainingTime)
                TotalText(look.seek, remaining = false, MaterialTheme.typography.labelMedium)
            }
        }
    }
    Column(Modifier.reportPlayerRegion(PlayerPreviewTarget.PROGRESS), verticalArrangement = Arrangement.spacedBy(TileGap)) {
        LyricLine(LyricLinePosition.ABOVE_PROGRESS)
        Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
            if (!look.style.mirrored) time()
            LookSurface(colors.tile, corner, Modifier.weight(1f).height(height)) {
                InkOn(colors.tile, accent = colors.accent.container) { LookBar(Modifier.padding(horizontal = 20.dp)) }
            }
            if (look.style.mirrored) time()
        }
        if (look.hasUnderProgress) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { UnderProgress() }
    }
}

/** Separate tiles instead of a joined group, like everything else on this page. */
@Composable
internal fun BlocksActions(actions: List<PlayerCustomAction>) {
    val look = LocalLook.current
    if (look.model.style.separatedBottomActions || actions.isEmpty() || !look.onlyActions()) {
        LookActions(actions = actions)
        return
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = MinTouch).reportPlayerRegion(PlayerPreviewTarget.BOTTOM),
        horizontalArrangement = Arrangement.spacedBy(TileGap),
    ) {
        actions.forEach { LookAction(it, Modifier.weight(1f).height(look.controlHeight(72.dp)), startCorner = 20.dp) }
    }
}

private val TileGap = 8.dp
private const val CoverWeight = 2.1f
