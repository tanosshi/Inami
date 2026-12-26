package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.QualityBadgePosition

@Composable
internal fun LoudLyricsPicture(modifier: Modifier) {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    Box(modifier.reportPlayerRegion(PlayerPreviewTarget.LYRIC)) {
        look.slots.loudLyrics(Modifier.fillMaxSize(), colors.page.ink, colors.barColor, look.style.textSizePercent / 100f) { LoudTitle() }
    }
}

/** A song without timed lyrics gets its title in the same voice. */
@Composable
private fun LoudTitle() {
    val look = LocalLook.current
    val percent = look.style.textSizePercent
    val sizes = remember(percent) { hugeSizes(LoudSize, percent) }
    val text = remember(look.song.title) { AnnotatedString(look.song.title) }
    val centered = look.model.centerTrackInfo
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) {
        Text(
            text = text,
            style = rememberFittingStyle(text, MaterialTheme.typography.displayLargeEmphasized, sizes, constraints),
            overflow = TextOverflow.Ellipsis,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun LoudLyricsCard() {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val coverCorner = RoundedCornerShape(cardCorner(16.dp))
    LookSurface(colors.card, cardCorner(32.dp), Modifier.fillMaxWidth()) {
        InkOn(colors.card, accent = colors.accent.container) {
            // Card corner 32 minus its 16 padding leaves 16 for the cover and the buttons.
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val cover: @Composable () -> Unit = {
                        LookCover(Modifier.size(64.dp)) {
                            shape = coverCorner
                            clip = true
                        }
                    }
                    if (!look.style.mirrored) cover()
                    Column(Modifier.weight(1f).reportPlayerRegion(PlayerPreviewTarget.DETAILS)) {
                        LookTitle(look.song, look.model.style, TitleStep.TITLE, maxLines = 1)
                        LookArtist(look.song)
                        look.slots.qualityBadge(QualityBadgePosition.TRACK_INFO)
                    }
                    TrailingExtras()
                    look.besideTitle.forEach { LookAction(it, Modifier.size(MinTouch), colors.onCard) }
                    if (look.style.mirrored) cover()
                }
                LookProgress()
                LookTransport(LoudTransport, side = colors.onCard)
            }
        }
    }
}

private val LoudTransport = TransportDesign(68.dp, 100f, 148f, playPlaying = 16.dp, playPaused = 34.dp, sidePlaying = 16.dp, sidePaused = 16.dp)
private const val LoudSize = 72
