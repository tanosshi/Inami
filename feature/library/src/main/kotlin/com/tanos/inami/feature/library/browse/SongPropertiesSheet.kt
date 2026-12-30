package com.tanos.inami.feature.library.browse

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.SongOrigin
import com.tanos.inami.data.needsLosslessUpgrade
import com.tanos.inami.data.origin
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.streamOriginName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a song's full page opens. Only a song with its own library entry can be edited there. */
internal class FullSongPage(val editable: Boolean, val open: () -> Unit)

/** What Inami knows about [song]. The three facts people look for come first, large. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SongPropertiesSheet(song: Song, onDismiss: () -> Unit, onBack: () -> Unit, fullPage: FullSongPage? = null) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) { SongPropertiesContent(song, rememberOrigin(song), onBack, fullPage) }
}

@Composable
internal fun SongPropertiesContent(song: Song, origin: SongOrigin?, onBack: () -> Unit, fullPage: FullSongPage? = null) {
    val facts = remember(song) { song.facts() }
    val details = remember(song) { song.details() }
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Header(song, onBack)
        if (facts.isNotEmpty()) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                facts.forEach { FactTile(it, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
        val count = details.size + if (origin != null) 1 else 0
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            details.forEachIndexed { index, (label, value) -> DetailRow(label, value, index, count) }
            origin?.let { OriginRow(it, details.size, count) }
        }
        fullPage?.let { page ->
            HeroButton(
                label = if (page.editable) "Edit or see everything" else "See everything",
                primary = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = page.open,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Header(song: Song, onBack: () -> Unit) {
    val haptic = LocalHapticController.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ArtworkImage(song.artworkUri, contentDescription = null, modifier = Modifier.size(72.dp), shape = InamiArtworkShapes.tile)
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                listOf(song.artist, song.album).filter(String::isNotBlank).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip("Back to actions") {
            IconButton(
                onClick = {
                    haptic.quickClick()
                    onBack()
                },
                shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to actions") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FactTile(fact: SongFact, modifier: Modifier) {
    Surface(
        modifier = modifier,
        shape = cardShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            Text(fact.value, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            fact.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, index: Int, count: Int) {
    SegmentedListItem(index = index, count = count, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        LabelledValue(label, value, Modifier.weight(1f))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OriginRow(origin: SongOrigin, index: Int, count: Int) {
    val haptic = LocalHapticController.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    SegmentedListItem(index = index, count = count, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        LabelledValue(origin.label, origin.value, Modifier.weight(1f))
        if (origin.copyable) {
            val label = "Copy ${origin.label.lowercase()}"
            InamiTooltip(label) {
                IconButton(
                    onClick = {
                        haptic.successPulse()
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(origin.label, origin.value))) }
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) { Icon(Icons.Rounded.ContentCopy, contentDescription = label) }
            }
        }
    }
}

@Composable
private fun LabelledValue(label: String, value: String, modifier: Modifier) {
    Column(modifier.padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer {
            Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.MiddleEllipsis)
        }
    }
}

/** Null for the moment it takes to ask Android where the file lies. */
@Composable
private fun rememberOrigin(song: Song): SongOrigin? {
    val context = LocalContext.current.applicationContext
    return produceState<SongOrigin?>(null, song) { value = withContext(Dispatchers.IO) { song.origin(context) } }.value
}

internal data class SongFact(val value: String, val note: String? = null)

/** At most three: what it is, how it sounds, how big and long it is. A missing half leaves the other one on its own. */
internal fun Song.facts(): List<SongFact> = listOfNotNull(
    mimeType?.let(::formatName)?.let { SongFact(it, if (needsLosslessUpgrade()) "Compressed" else "Lossless") },
    fact(sampleRate?.takeIf { it > 0 }?.let { sampleRateLabel(it, mimeType) }, bitrate?.takeIf { it > 0 }?.let { "${it / 1_000} kbps" }),
    fact(sizeBytes.takeIf { it > 0 }?.let(::formatBytes), durationMs.takeIf { it > 0 }?.let(::formatDuration)),
)

private fun fact(value: String?, note: String?): SongFact? = when {
    value != null -> SongFact(value, note)
    note != null -> SongFact(note)
    else -> null
}

private fun Song.details(): List<Pair<String, String>> = buildList {
    if (year > 0) add("Year" to year.toString())
    if (genres.isNotEmpty()) add((if (genres.size == 1) "Genre" else "Genres") to genres.joinToString(", "))
    if (trackNumber > 0) add("Track number" to trackNumber.toString())
    if (discNumber > 0) add("Disc" to discNumber.toString())
    trackGainDb?.let { add("Track volume adjustment" to "${rounded(it)} dB") }
    albumGainDb?.let { add("Album volume adjustment" to "${rounded(it)} dB") }
    streamSourceBackend?.takeIf { it != StreamSource.SERVER }?.let { add("Streamed from" to streamOriginName.ifNullOrBlank(it.name)) }
}

private fun String?.ifNullOrBlank(other: String): String = if (isNullOrBlank()) other else this

private fun formatName(mimeType: String): String? {
    val type = mimeType.substringAfter('/').removePrefix("x-").lowercase()
    return when {
        type.isBlank() || type == "*" -> null
        "mpeg" in type || type == "mp3" -> "MP3"
        "mp4" in type || "m4a" in type -> "M4A"
        "aac" in type -> "AAC"
        "vorbis" in type || type == "ogg" -> "Ogg"
        "opus" in type -> "Opus"
        "wav" in type && "wavpack" !in type -> "WAV"
        "dsf" in type || "dff" in type || "dsd" in type -> "DSD"
        else -> type.uppercase()
    }
}

private fun formatDuration(durationMs: Long): String {
    val seconds = durationMs / 1_000
    val rest = (seconds % 60).toString().padStart(2, '0')
    return if (seconds >= 3_600) {
        "${seconds / 3_600}:${(seconds / 60 % 60).toString().padStart(2, '0')}:$rest"
    } else {
        "${seconds / 60}:$rest"
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> "${"%.2f".format(bytes / 1_073_741_824.0)} GB"
    bytes >= 1_048_576 -> "${"%.1f".format(bytes / 1_048_576.0)} MB"
    bytes >= 1_024 -> "${bytes / 1_024} KB"
    else -> "$bytes B"
}

private fun rounded(value: Double): String = "%.2f".format(value)

private fun sampleRateLabel(sampleRate: Int, mimeType: String?): String {
    val dsd = mimeType?.lowercase()?.let { "dsf" in it || "dff" in it || "dsd" in it } == true || sampleRate > 1_000_000
    if (dsd) return "DSD${if (sampleRate % 44_100 == 0) sampleRate / 44_100 else sampleRate / 48_000}"
    return if (sampleRate % 1_000 == 0) "${sampleRate / 1_000} kHz" else "${"%.1f".format(sampleRate / 1_000.0)} kHz"
}
