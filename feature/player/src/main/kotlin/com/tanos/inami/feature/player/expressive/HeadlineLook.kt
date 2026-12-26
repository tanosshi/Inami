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
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.QualityBadgePosition

/** The title set as large as it fits, with the cover standing between its words like a letter. */
@Composable
internal fun HeadlinePicture(modifier: Modifier) {
    val look = LocalLook.current
    val style = look.style
    val shape = rememberLookShape(style, look.playing, look.song.id, cover = look.model.coverTurn)
    val title = look.song.title.ifBlank { "Unknown song" }
    val coverAt = remember(title, style.mirrored) {
        val afterFirstWord = title.indexOf(' ') + 1
        if (style.mirrored || afterFirstWord <= 0) 0 else afterFirstWord
    }
    val text = remember(title, coverAt) {
        buildAnnotatedString {
            append(title, 0, coverAt)
            appendInlineContent(CoverId, CoverStandIn)
            append(' ')
            append(title, coverAt, title.length)
        }
    }
    val base = MaterialTheme.typography.displayLargeEmphasized
    val percent = style.textSizePercent * when (look.model.style.titleSize) {
        PlayerTitleSize.COMPACT -> 85
        PlayerTitleSize.REGULAR -> 100
        PlayerTitleSize.LARGE -> 115
    } / 100
    val sizes = remember(percent) { hugeSizes(HeadlineSize, percent) }
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val fitted = rememberFittingStyle(text, base, sizes, constraints) { size ->
            AnnotatedString.Range(coverPlaceholder(size), coverAt, coverAt + CoverStandIn.length)
        }
        val size = fitted.fontSize.value.toInt()
        Text(
            text = text,
            style = fitted,
            color = LocalContentColor.current,
            textAlign = if (look.model.centerTrackInfo) TextAlign.Center else TextAlign.Start,
            overflow = TextOverflow.Ellipsis,
            inlineContent = mapOf(
                CoverId to InlineTextContent(coverPlaceholder(size)) {
                    LookCover(Modifier.fillMaxSize().padding(2.dp), reach = shape.reach) {
                        this.shape = shape.current
                        clip = true
                        rotationZ = CoverTilt * look.playing.value
                        translationX = look.swipe.offset.value
                    }
                },
            ),
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = title
                heading()
            },
        )
    }
}

private fun coverPlaceholder(size: Int) = Placeholder((size * 1.12f).sp, (size * 1.06f).sp, PlaceholderVerticalAlign.TextCenter)

@Composable
internal fun HeadlineArtist() {
    val look = LocalLook.current
    val centered = look.model.centerTrackInfo
    Row(Modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.DETAILS), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
            LyricLine(LyricLinePosition.ABOVE_TITLE)
            LookArtist(look.song, style = MaterialTheme.typography.titleLarge)
            look.slots.qualityBadge(QualityBadgePosition.TRACK_INFO)
        }
        TrailingExtras()
    }
}

@Composable
internal fun HeadlineProgress() {
    val look = LocalLook.current
    Column(Modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.PROGRESS)) {
        LyricLine(LyricLinePosition.ABOVE_PROGRESS)
        ElapsedText(
            seek = look.seek,
            style = if (look.controlScale < CompactScale) MaterialTheme.typography.headlineLargeEmphasized else MaterialTheme.typography.displayLargeEmphasized,
            remaining = look.model.style.remainingTime,
            modifier = Modifier.align(if (look.style.mirrored) Alignment.Start else Alignment.End),
        )
        LookBar()
        if (look.hasUnderProgress) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { UnderProgress() }
    }
}

/** The buttons that go into the grid next to play, below the two skip buttons. */
internal val LookContext.headlineTiles: List<PlayerCustomAction>
    get() = at(PlayerActionPosition.TRANSPORT_START) + besideTitle + at(PlayerActionPosition.TRANSPORT_END)

internal const val HeadlineTiles = 4

@Composable
internal fun HeadlineControls() {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val tiles = look.headlineTiles.take(HeadlineTiles).chunked(2)
    val rows = 1 + tiles.size
    val height = look.controlHeight(212.dp).coerceAtLeast(MinTouch * rows + 8.dp * (rows - 1))
    val play: @Composable (Modifier) -> Unit = { modifier ->
        PlayButton(morphCorners(playing = 48.dp, paused = 98.dp), colors.accent, modifier.height(height), glyph = 64.dp)
    }
    val grid: @Composable (Modifier) -> Unit = { modifier ->
        val cell = (height - 8.dp * (rows - 1)) / rows
        val corners = morphCorners(playing = 20.dp, paused = 28.dp)
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SkipButton(false, corners, colors.side, Modifier.weight(1f).height(cell))
                SkipButton(true, corners, colors.side, Modifier.weight(1f).height(cell))
            }
            tiles.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { LookAction(it, Modifier.weight(1f).height(cell), startCorner = 20.dp) }
                }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.CONTROLS),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (look.style.mirrored) grid(Modifier.weight(160f))
        play(Modifier.weight(196f))
        if (!look.style.mirrored) grid(Modifier.weight(160f))
    }
}

private const val CoverId = "cover"
private const val CoverStandIn = "\uFFFD"
private const val CoverTilt = -8f
private const val HeadlineSize = 68
private const val CompactScale = 0.8f
