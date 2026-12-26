package com.tanos.inami.feature.player.expressive

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.blocksPlayerDrag
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.QualityBadgePosition

/** A tall cover with one sharp corner towards the bar, and the song standing upright next to it. */
@Composable
internal fun SideBarPicture(modifier: Modifier) {
    val look = LocalLook.current
    val mirrored = look.style.mirrored
    val soft = cardCorner(48.dp)
    val sharp = cardCorner(12.dp)
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val cover: @Composable () -> Unit = {
            LookCover(Modifier.weight(1f).fillMaxHeight()) {
                val round = soft.toPx()
                val odd = lerp(round, sharp.toPx(), look.playing.value).coerceAtLeast(0f)
                shape = RoundedCornerShape(
                    topStart = if (mirrored) odd else round,
                    topEnd = if (mirrored) round else odd,
                    bottomEnd = round,
                    bottomStart = round,
                )
                clip = true
                translationX = look.swipe.offset.value * 0.5f
            }
        }
        if (!mirrored) cover()
        UprightSeek(Modifier.width(SideWidth).fillMaxHeight())
        if (mirrored) cover()
    }
}

@Composable
private fun UprightSeek(modifier: Modifier) {
    val look = LocalLook.current
    val seek = look.seek
    val colors = LocalLookColors.current
    val held = animateFloatAsState(if (seek.dragging) 1f else 0f, InamiMotion.current.fastSpatial(), label = "uprightHeld")
    val totalCovered by remember(seek) { derivedStateOf { seek.shown > 1f - LabelShare } }
    val elapsedCovered by remember(seek) { derivedStateOf { seek.shown > LabelShare } }
    Box(
        modifier
            .reportPlayerRegion(PlayerPreviewTarget.PROGRESS)
            .blocksPlayerDrag()
            .seekSemantics(seek)
            .pointerInput(seek) {
                if (!seek.enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var finished = false
                    try {
                        seek.hold(1f - down.position.y / size.height)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                finished = true
                                break
                            }
                            change.consume()
                            seek.hold(1f - change.position.y / size.height)
                        }
                    } finally {
                        if (finished) seek.release() else seek.cancel()
                    }
                }
            }
            .clip(RoundedCornerShape(cardCorner(28.dp)))
            .drawBehind {
                // The handle parts the track in two, with a gap on both sides, like Material's own slider.
                val handle = lerp(HandleHeight.toPx(), HandleHeight.toPx() / 2f, held.value).coerceAtLeast(1f)
                val gap = HandleGap.toPx()
                val inner = CornerRadius(TrackInner.toPx())
                val travel = size.height - handle
                val line = travel * (1f - seek.shown) + handle / 2f
                val above = line - handle / 2f - gap
                val below = line + handle / 2f + gap
                if (above > 0f) drawRoundRect(colors.side.container, Offset.Zero, Size(size.width, above), inner)
                if (below < size.height) {
                    drawRoundRect(colors.accent.container, Offset(0f, below), Size(size.width, size.height - below), inner)
                }
                drawRoundRect(colors.accent.container, Offset(0f, line - handle / 2f), Size(size.width, handle), CornerRadius(handle / 2f))
            },
    ) {
        TotalText(
            seek = seek,
            remaining = look.model.style.remainingTime,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = if (totalCovered) colors.accent.ink else colors.side.ink,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp),
        )
        ElapsedText(
            seek = seek,
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = if (elapsedCovered) colors.accent.ink else colors.side.ink,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
        )
    }
}

/** The title keeps the cover's width and the buttons the bar's, so both columns run down the page. */
@Composable
internal fun SideBarDetails() {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val tiles = look.besideTitle
    val tileHeight = if (tiles.size > 2) MinTouch else look.controlHeight(60.dp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LyricLine(LyricLinePosition.ABOVE_PROGRESS)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val buttons: @Composable () -> Unit = {
                Column(Modifier.width(SideWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tiles.forEachIndexed { index, action ->
                        LookAction(
                            action = action,
                            modifier = Modifier.fillMaxWidth().height(tileHeight),
                            colors = if (index == 0) colors.highlight else colors.tile,
                            startCorner = 20.dp,
                        )
                    }
                }
            }
            if (look.style.mirrored && tiles.isNotEmpty()) buttons()
            Column(
                Modifier.weight(1f).reportPlayerRegion(PlayerPreviewTarget.DETAILS),
                horizontalAlignment = if (look.model.centerTrackInfo) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                LyricLine(LyricLinePosition.ABOVE_TITLE)
                LookTitle(look.song, look.model.style, TitleStep.DISPLAY, centered = look.model.centerTrackInfo)
                LookArtist(look.song, Modifier.padding(top = 2.dp), MaterialTheme.typography.titleLarge)
                look.slots.qualityBadge(QualityBadgePosition.TRACK_INFO)
                UnderProgress()
            }
            TrailingExtras()
            if (!look.style.mirrored && tiles.isNotEmpty()) buttons()
        }
    }
}

private val SideWidth = 92.dp
private val HandleHeight = 4.dp
private val HandleGap = 6.dp
private val TrackInner = 8.dp
private const val LabelShare = 0.12f
