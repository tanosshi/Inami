package com.tanos.inami.feature.shell.settings.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.common.timeAgo
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.AudioAccess
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.feature.shell.settings.songinfo.grouped
import kotlinx.coroutines.delay

/** What the hero has to say besides its numbers. Only the most pressing one is shown. */
@Immutable
internal sealed interface HeroNote {
    data class Reading(val done: Int, val total: Int) : HeroNote
    data class Finished(val added: Int, val removed: Int) : HeroNote
    data class LostFolders(val count: Int) : HeroNote
    data object Failed : HeroNote
    data object NoAccess : HeroNote
    data object NoSongs : HeroNote
}

internal fun heroNote(overview: LibraryOverview, allowed: Boolean): HeroNote? {
    val scan = overview.scan
    return when {
        scan is ScanStep.Reading -> HeroNote.Reading(scan.done, scan.total)
        !allowed -> HeroNote.NoAccess
        scan == ScanStep.Failed -> HeroNote.Failed
        overview.lostFolders > 0 -> HeroNote.LostFolders(overview.lostFolders)
        overview.songs == 0 -> HeroNote.NoSongs
        scan is ScanStep.Finished -> HeroNote.Finished(scan.added, scan.removed)
        else -> null
    }
}

/** The page's one big moment: how much music there is, where it comes from, and the two things to do about it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LibraryHero(overview: LibraryOverview, access: AudioAccess, onScan: () -> Unit, onFolders: () -> Unit) {
    val haptic = LocalHapticController.current
    val shape = cardShapes.extraLargeIncreased
    val colors = MaterialTheme.colorScheme
    val note = heroNote(overview, access.allowed)
    val mood = when (note) {
        is HeroNote.Reading -> CountMood.READING
        HeroNote.Failed -> CountMood.FAILED
        else -> CountMood.CALM
    }
    var before by remember { mutableStateOf(mood) }
    LaunchedEffect(mood) {
        if (before == CountMood.READING) {
            when (mood) {
                CountMood.CALM -> haptic.successPulse()
                CountMood.FAILED -> haptic.elasticBounce()
                CountMood.READING -> Unit
            }
        }
        before = mood
    }

    Surface(
        shape = shape,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().then(searchTargetModifier(stringResource(R.string.library_music_folders), shape, onCard = true)),
    ) {
        Column(Modifier.padding(HeroPadding)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val room = maxWidth
                val stacked = LocalDensity.current.fontScale > STACK_FROM_FONT_SCALE || room < 256.dp
                val count = @Composable { modifier: Modifier -> SongCount(overview.songs, mood, modifier) }
                if (stacked) {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        count(Modifier.size(minOf(room, 208.dp)))
                        LibraryFacts(overview, access.allowed, Modifier.fillMaxWidth())
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        count(Modifier.width(minOf(room * 0.56f, 192.dp)).aspectRatio(1f))
                        LibraryFacts(overview, access.allowed, Modifier.weight(1f))
                    }
                }
            }
            NoteArea(note)
            Box(Modifier.padding(top = HeroPadding)) {
                HeroActions(note, scanning = note is HeroNote.Reading, access.ask, onScan, onFolders)
            }
        }
    }
}

@Composable
private fun SongCount(songs: Int?, mood: CountMood, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val ink = if (mood == CountMood.FAILED) colors.onError else colors.onPrimary
    val spoken = songs?.let { pluralStringResource(R.plurals.library_songs, it, it.grouped()) }.orEmpty()
    SongCountShape(mood, modifier) {
        if (songs == null) return@SongCountShape
        Column(
            Modifier.fillMaxWidth(NUMBER_WIDTH).clearAndSetSemantics {
                contentDescription = spoken
                heading()
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures()
            Text(
                songs.grouped(),
                style = style,
                color = ink,
                maxLines = 1,
                textAlign = TextAlign.Center,
                autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = style.fontSize),
            )
            Text(
                pluralStringResource(R.plurals.library_songs_word, songs),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = ink,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = MaterialTheme.typography.titleMediumEmphasized.fontSize),
            )
        }
    }
}

@Composable
private fun LibraryFacts(overview: LibraryOverview, allowed: Boolean, modifier: Modifier) {
    val lastScan = overview.lastScanAtMs
    val now by produceState(System.currentTimeMillis(), lastScan) {
        while (true) {
            value = System.currentTimeMillis()
            delay(MINUTE_MS)
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val folders = overview.folders.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.library_folders, it, it.grouped()) }
        Fact(
            label = stringResource(R.string.library_music_from),
            value = when {
                folders == null -> stringResource(R.string.library_this_phone)
                allowed -> stringResource(R.string.library_this_phone_and, folders)
                else -> folders
            },
        )
        if (lastScan != null) Fact(stringResource(R.string.library_last_scan), timeAgo(lastScan, now).replaceFirstChar(Char::uppercase))
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(value, style = MaterialTheme.typography.titleLargeEmphasized)
    }
}

@Composable
private fun NoteArea(note: HeroNote?) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = note,
        contentKey = { it?.javaClass },
        transitionSpec = {
            (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.94f)) togetherWith fadeOut(motion.fastEffects())
        },
        label = "libraryNote",
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    ) { shown ->
        if (shown == null) return@AnimatedContent Box(Modifier.fillMaxWidth())
        Box(Modifier.padding(top = HeroPadding)) { NoteOf(shown) }
    }
}

@Composable
private fun NoteOf(note: HeroNote) = when (note) {
    is HeroNote.Reading -> ReadingNote(note)
    is HeroNote.Finished -> Note(Icons.Rounded.Check, finishedText(note))
    is HeroNote.LostFolders -> Note(
        Icons.Rounded.FolderOff,
        pluralStringResource(R.plurals.library_folders_lost, note.count, note.count),
        stringResource(R.string.library_folders_lost_help),
    )
    HeroNote.Failed -> Note(Icons.Rounded.ErrorOutline, stringResource(R.string.library_scan_failed))
    HeroNote.NoAccess -> Note(Icons.Rounded.Lock, stringResource(R.string.library_no_access), stringResource(R.string.library_no_access_help))
    HeroNote.NoSongs -> Note(null, stringResource(R.string.shell_no_songs_yet), stringResource(R.string.library_no_songs_help))
}

@Composable
private fun finishedText(note: HeroNote.Finished): String {
    val added = note.added.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.library_added, it, it.grouped()) }
    val removed = note.removed.takeIf { it > 0 }?.let { stringResource(R.string.library_removed, it.grouped()) }
    return listOfNotNull(added, removed).joinToString(", ").ifEmpty { stringResource(R.string.library_nothing_new) }
}

@Composable
private fun Note(icon: ImageVector?, title: String, detail: String? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = cardShapes.medium,
        color = colors.surfaceContainerLowest,
        contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = colors.primary)
            Column {
                Text(title, style = MaterialTheme.typography.titleSmallEmphasized)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReadingNote(note: HeroNote.Reading) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (note.total > 0) {
                stringResource(R.string.library_reading_count, note.done.grouped(), note.total.grouped())
            } else {
                stringResource(R.string.library_looking_for_music)
            },
            style = MaterialTheme.typography.titleSmallEmphasized.tabularFigures(),
        )
        val track = colors.onPrimaryContainer.copy(alpha = TRACK_ALPHA)
        if (note.total > 0) {
            LinearWavyProgressIndicator(
                progress = { (note.done.toFloat() / note.total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                trackColor = track,
            )
        } else {
            LinearWavyProgressIndicator(Modifier.fillMaxWidth(), trackColor = track)
        }
    }
}

/** What helps most right now is the filled button and comes first. */
@Composable
private fun HeroActions(note: HeroNote?, scanning: Boolean, onAllow: () -> Unit, onScan: () -> Unit, onFolders: () -> Unit) {
    val folders = stringResource(R.string.library_folders)
    val scan = stringResource(if (note == HeroNote.Failed) R.string.shell_try_again else R.string.library_scan_now)
    val foldersFirst = note == HeroNote.NoSongs || note is HeroNote.LostFolders
    val stacked = LocalDensity.current.fontScale > STACK_FROM_FONT_SCALE
    val buttons = @Composable { modifier: Modifier ->
        when {
            note == HeroNote.NoAccess -> {
                HeroButton(stringResource(R.string.library_allow_access), primary = true, modifier = modifier, onClick = onAllow)
                HeroButton(folders, primary = false, modifier = modifier, onClick = onFolders)
            }
            foldersFirst -> {
                HeroButton(folders, primary = true, modifier = modifier, onClick = onFolders)
                HeroButton(scan, primary = false, modifier = modifier, onClick = onScan)
            }
            else -> {
                HeroButton(scan, primary = true, enabled = !scanning, modifier = modifier, onClick = onScan)
                HeroButton(folders, primary = false, modifier = modifier, onClick = onFolders)
            }
        }
    }
    if (stacked) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons(Modifier.fillMaxWidth()) }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons(Modifier.weight(1f)) }
    }
}

private val HeroPadding = 20.dp
private const val STACK_FROM_FONT_SCALE = 1.25f
private const val NUMBER_WIDTH = 0.72f
private const val TRACK_ALPHA = 0.16f
private const val MINUTE_MS = 60_000L
