package com.tanos.inami.feature.recap.ui

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.recap.RecapUiState
import com.tanos.inami.feature.recap.deck.RecapFormat
import com.tanos.inami.feature.recap.savePoster
import com.tanos.inami.model.RecapStory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class PosterFormat(val label: String, val width: Dp, val height: Dp) {
    STORY("Story", 360.dp, 640.dp),
    SQUARE("Square", 360.dp, 360.dp),
}

private const val POSTER_EXPORT_WIDTH = 1080

@Composable
fun RecapPoster(
    story: RecapStory,
    tone: RecapTone,
    serial: String,
    format: PosterFormat,
    includeSongs: Boolean,
    is24Hour: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = tone.scheme
    val totals = story.recap.totals
    val amount = RecapFormat.listening(story.listeningMs)
    val square = format == PosterFormat.SQUARE
    val artistLimit = when {
        square -> if (includeSongs) 1 else 2
        else -> if (includeSongs) 3 else 5
    }
    val artists = story.recap.topArtists.filter { it.playCount > 0 }.take(artistLimit)
    val songs = story.recap.topSongs.filter { it.plays > 0 }.take(if (square) 1 else 3)
    val facts = recapFacts(story, is24Hour).take(3)
    val ink = tone.ink
    val muted = tone.inkMuted
    Box(modifier.requiredSize(format.width, format.height).clipToBounds().background(tone.ground)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 20.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    PosterMono("Inami", ink)
                    PosterMono("Listening record", muted)
                }
                PosterMono("No. ${story.year}-$serial", muted)
            }
            Box(Modifier.fillMaxWidth().height(if (square) 92.dp else 168.dp), contentAlignment = Alignment.CenterStart) {
                ContourText(
                    text = story.year.toString(),
                    style = displayStyle(if (square) 92 else 176, FontWeight.Black, tracking = -0.04f),
                    bands = listOf(scheme.primaryContainer, scheme.tertiary, scheme.secondaryContainer, scheme.primary),
                    fill = tone.ground,
                    band = if (square) 3.dp else 4.dp,
                    modifier = Modifier.offset(x = (-14).dp),
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(amount.value, style = displayStyle(if (square) 48 else 76, FontWeight.Medium, tracking = -0.05f), color = tone.accent)
                Spacer(Modifier.width(8.dp))
                Text(
                    "${amount.unit} of music",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = ink,
                    modifier = Modifier.weight(1f).padding(bottom = 10.dp),
                )
                val topArtist = story.topArtist
                if (topArtist != null && !square) {
                    RecapArt(
                        model = story.artwork.artist(topArtist.name),
                        name = topArtist.name,
                        size = 64.dp,
                        shape = RecapShapes.cookie,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }
            PosterMono(
                "${RecapFormat.count(totals.plays)} plays · ${RecapFormat.count(totals.songs)} songs · ${RecapFormat.count(totals.artists)} artists",
                muted,
            )
            Spacer(Modifier.height(if (square) 8.dp else 22.dp))
            val artistRows = artists.map { it.name to RecapFormat.count(it.playCount) }
            val songRows = songs.map { "${it.title} · ${it.artist}" to RecapFormat.count(it.plays) }
            if (square && includeSongs && artistRows.isNotEmpty() && songRows.isNotEmpty()) {
                PosterRanking("Most played", artistRows + songRows, tone, markers = listOf("Artist", "Song"))
            } else if (artists.isNotEmpty()) {
                PosterRanking(if (artists.size == 1) "Top artist" else "Top artists", artistRows, tone)
            }
            if (!square && includeSongs && songs.isNotEmpty()) {
                Spacer(Modifier.height(if (square) 6.dp else 14.dp))
                PosterRanking("Top songs", songRows, tone)
            }
            Spacer(Modifier.weight(1f))
            Perforation(tone)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                (facts.ifEmpty { listOf("Plays" to RecapFormat.count(totals.plays)) }).forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        PosterMono(label, muted)
                        Text(
                            value,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterMono(text: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MonoStyle.copy(fontSize = 9.sp, lineHeight = 12.sp), color = color, modifier = modifier, maxLines = 1)
}

@Composable
private fun PosterRanking(title: String, rows: List<Pair<String, String>>, tone: RecapTone, markers: List<String>? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        PosterMono(title, tone.accent)
        rows.forEachIndexed { index, (name, value) ->
            Row(verticalAlignment = Alignment.Bottom) {
                PosterMono(
                    markers?.getOrNull(index) ?: "%02d".format(index + 1),
                    tone.inkMuted,
                    Modifier.width(if (markers != null) 48.dp else 24.dp),
                )
                Box(Modifier.weight(1f).padding(end = 6.dp), contentAlignment = Alignment.BottomStart) {
                    DottedLeader(tone, Modifier.fillMaxWidth().padding(bottom = 5.dp))
                    Text(
                        name,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Medium),
                        color = tone.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.background(tone.ground).padding(end = 6.dp),
                    )
                }
                PosterMono(value, tone.inkMuted)
            }
        }
    }
}

@Composable
private fun DottedLeader(tone: RecapTone, modifier: Modifier) {
    Canvas(modifier.height(2.dp)) {
        drawLine(
            tone.inkMuted,
            Offset(0f, size.height / 2f),
            Offset(size.width, size.height / 2f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 3.dp.toPx())),
        )
    }
}

@Composable
private fun Perforation(tone: RecapTone) {
    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        val notch = 8.dp.toPx()
        val edge = 22.dp.toPx()
        drawCircle(tone.shape, notch, Offset(-edge, size.height / 2f))
        drawCircle(tone.shape, notch, Offset(size.width + edge, size.height / 2f))
        drawLine(
            tone.inkMuted,
            Offset(notch - edge + 6.dp.toPx(), size.height / 2f),
            Offset(size.width + edge - notch - 6.dp.toPx(), size.height / 2f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PosterSheet(ready: RecapUiState.Ready, is24Hour: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var format by rememberSaveable { mutableStateOf(PosterFormat.STORY) }
    var includeSongs by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val tone = ready.tones.getValue(ToneRecipe.OPENING)
    val layer = rememberGraphicsLayer()
    val density = LocalDensity.current
    val story = ready.deck.story

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Your poster", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium))
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val previewHeight = if (format == PosterFormat.STORY) 420.dp else 300.dp
                val fit = minOf(maxWidth / format.width, previewHeight / format.height)
                Box(
                    Modifier
                        .size(format.width * fit, format.height * fit)
                        .clip(MaterialTheme.shapes.large)
                        .semantics { contentDescription = "Poster preview" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .requiredSize(format.width, format.height)
                            .graphicsLayer {
                                scaleX = fit
                                scaleY = fit
                            }
                            .drawWithContent {
                                val exportScale = POSTER_EXPORT_WIDTH / size.width
                                val exportSize = IntSize(
                                    POSTER_EXPORT_WIDTH,
                                    (size.height * exportScale).roundToInt(),
                                )
                                layer.record(exportSize) {
                                    scale(exportScale, exportScale, pivot = Offset.Zero) { this@drawWithContent.drawContent() }
                                }
                                drawContent()
                            },
                    ) {
                        CompositionLocalProvider(
                            LocalChapter provides ChapterContext(tone, 0, story.year, is24Hour, PaddingValues()),
                        ) {
                            RecapPoster(story, tone, ready.serial, format, includeSongs, is24Hour)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                PosterFormat.entries.forEachIndexed { index, option ->
                    ToggleButton(
                        checked = format == option,
                        onCheckedChange = {
                            haptic.quickClick()
                            format = option
                        },
                        shapes = if (index == 0) {
                            ButtonGroupDefaults.connectedLeadingButtonShapes()
                        } else {
                            ButtonGroupDefaults.connectedTrailingButtonShapes()
                        },
                        modifier = Modifier.width(120.dp).heightIn(min = 48.dp),
                    ) { Text(option.label) }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .semantics(mergeDescendants = true) {
                        role = Role.Switch
                        toggleableState = ToggleableState(includeSongs)
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Include song titles", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Artists and totals are always shown",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = includeSongs, onCheckedChange = {
                    haptic.toggleSwitch()
                    includeSongs = it
                })
            }
            if (failed) {
                Text(
                    "The poster couldn't be created. Try again.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Button(
                onClick = {
                    if (busy) return@Button
                    haptic.quickClick()
                    busy = true
                    failed = false
                    scope.launch {
                        try {
                            val bitmap = layer.toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
                            val uri = savePoster(context, bitmap, story.year)
                            bitmap.recycle()
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "image/png"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                clipData = ClipData.newRawUri("Inami recap", uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(send, "Share your recap"))
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
            ) {
                if (busy) {
                    LoadingIndicator(Modifier.size(ButtonDefaults.MediumIconSize))
                } else {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                }
                Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
                Text(if (busy) "Preparing" else "Share", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
            Text(
                "Made on this phone. Nothing is uploaded unless you send it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}
