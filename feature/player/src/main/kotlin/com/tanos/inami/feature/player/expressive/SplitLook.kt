package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.PlayerActionPosition

/** The cover at the start of the upper half. A tap anywhere on that half opens the lyrics. */
@Composable
internal fun SplitPicture(modifier: Modifier) {
    val look = LocalLook.current
    val sharp = cardCorner(24.dp)
    BoxWithConstraints(modifier, contentAlignment = if (look.style.mirrored) Alignment.CenterEnd else Alignment.CenterStart) {
        val side = minOf(maxWidth, maxHeight) * (look.style.pictureSizePercent / 100f)
        LookCover(Modifier.size(side)) {
            shape = leafShape(size, sharp.toPx(), look.playing.value, bottomEnd = false, mirrored = look.style.mirrored)
            clip = true
            translationX = look.swipe.offset.value
        }
    }
}

/** The lower half of the page: one play button, the bar and the skip buttons on a single colour. */
@Composable
internal fun SplitControls(modifier: Modifier, bleeds: Boolean) {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val deep = cardCorner(72.dp)
    val shallow = cardCorner(28.dp)
    val path = remember { Path() }
    InkOn(colors.accent) {
        BoxWithConstraints(
            modifier
                .fillMaxWidth()
                .then(if (look.wide) Modifier else Modifier.pastTheEdges(PageEdge))
                .drawBehind {
                    // One deep corner towards the cover while playing; paused, both halves meet evenly.
                    val even = shallow.toPx()
                    val round = lerp(even, deep.toPx(), look.playing.value).coerceIn(0f, size.height / 2f)
                    val foot = if (bleeds) 0f else even
                    val left = if (look.style.mirrored) even else round
                    val right = if (look.style.mirrored) round else even
                    path.rewind()
                    path.addRoundRect(
                        RoundRect(
                            0f, 0f, size.width, size.height + if (bleeds) SplitBelow.toPx() else 0f,
                            CornerRadius(left), CornerRadius(right), CornerRadius(foot), CornerRadius(foot),
                        ),
                    )
                    drawPath(path, colors.accent.container)
                }
                .padding(horizontal = PageEdge)
                .padding(top = 12.dp, bottom = if (bleeds) 0.dp else 16.dp),
        ) {
            // Without the height for a button of its own, play joins the skip buttons.
            val low = look.wide || maxHeight < SplitPlayRoom
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!low) SplitPlay(Modifier.fillMaxWidth().weight(1f))
                LookProgress()
                Row(
                    Modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.CONTROLS),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val corners = morphCorners(playing = 44.dp, paused = 28.dp)
                    val height = look.controlHeight(if (look.wide) 112.dp else 88.dp)
                    val extras = look.at(PlayerActionPosition.TRANSPORT_START) + look.at(PlayerActionPosition.TRANSPORT_END)
                    SkipButton(false, corners, colors.card, Modifier.weight(1f).height(height), glyph = 40.dp)
                    if (low) SplitPlay(Modifier.weight(1.4f).height(height))
                    extras.forEach { LookAction(it, Modifier.size(SideActionSize), colors = colors.card) }
                    SkipButton(true, corners, colors.card, Modifier.weight(1f).height(height), glyph = 40.dp)
                }
            }
        }
    }
}

/** Play and pause, with nothing around it but the colour of its half. */
@Composable
private fun SplitPlay(modifier: Modifier) {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val corner = cardCorner(48.dp)
    LookButton(
        onClick = look.callbacks.onPlayPause,
        label = if (look.state.isPlaying) "Pause" else "Play",
        colors = LookPair(Color.Transparent, colors.accent.ink),
        corners = { ButtonCorners(corner) },
        enabled = LocalBackendUiPolicy.current.playback,
        modifier = modifier,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val glyph: Dp = (minOf(maxWidth, maxHeight) * 0.86f).coerceIn(28.dp, 168.dp)
            Box(
                Modifier.graphicsLayer {
                    val scale = lerp(1f, PlayingGlyph, look.playing.value)
                    scaleX = scale
                    scaleY = scale
                },
            ) { PlayGlyph(glyph) }
        }
    }
}

private val SplitPlayRoom = 212.dp
private val SplitBelow = 240.dp
private const val PlayingGlyph = 0.86f
