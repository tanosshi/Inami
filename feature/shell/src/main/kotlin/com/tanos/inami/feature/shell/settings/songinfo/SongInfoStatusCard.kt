package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.EnrichingSong
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.model.CustomProviderCategory
import kotlinx.coroutines.delay

internal const val STATUS_CARD_TITLE = "Enrich your songs"

private val CardShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = 32.dp, bottomEnd = 12.dp)

/** What is missing, what is being done about it and the button that starts it. */
@Composable
internal fun SongInfoStatusCard(
    card: SongInfoCard,
    sheetOpen: Boolean,
    viewModel: SongInfoViewModel,
    onOpenMisses: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val motion = InamiMotion.current
    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().then(searchTargetModifier(STATUS_CARD_TITLE, CardShape, onCard = true)),
    ) {
        AnimatedContent(
            targetState = card,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()))
                    .using(SizeTransform(clip = false) { _, _ -> motion.spatial() })
            },
            label = "songInfoCard",
        ) { shown ->
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (shown) {
                    SongInfoCard.Loading -> LoadingBody()
                    is SongInfoCard.NoSongs -> NoSongsBody(shown.adding, onOpenLibrary)
                    is SongInfoCard.NoSources -> NoSourcesBody(viewModel)
                    is SongInfoCard.Missing -> MissingBody(shown, sheetOpen, viewModel, onOpenMisses)
                    is SongInfoCard.Running -> RunningBody(shown, viewModel)
                    is SongInfoCard.Busy -> BusyBody(shown, viewModel)
                    is SongInfoCard.Offline -> OfflineBody(shown, viewModel)
                    is SongInfoCard.Paused -> PausedBody("Paused", progressText(shown.done, shown.total), viewModel)
                    is SongInfoCard.Stopped ->
                        PausedBody("Stopped early", "${shown.reason} · ${progressText(shown.done, shown.total)}", viewModel, failed = true)
                    is SongInfoCard.NotFound -> NotFoundBody(shown, viewModel, onOpenMisses)
                    is SongInfoCard.Complete -> CompleteBody(shown, viewModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingBody() {
    // A quick answer should not flash an indicator.
    val slow by produceState(false) {
        delay(LOADING_DELAY_MS)
        value = true
    }
    Box(Modifier.fillMaxWidth().height(128.dp), contentAlignment = Alignment.Center) {
        if (slow) LoadingIndicator(Modifier.size(48.dp))
    }
}

@Composable
private fun NoSongsBody(adding: Boolean, onOpenLibrary: () -> Unit) {
    if (adding) {
        StateHeader(icon = null, title = "Your music is being added", detail = "You can enrich it as soon as the first songs are here.")
        return
    }
    StateHeader(Icons.Rounded.LibraryMusic, "Add music first", "Then Inami can fill in covers, lyrics and more.")
    CardActions {
        PrimaryButton("Open Library", onOpenLibrary)
    }
}

@Composable
private fun NoSourcesBody(viewModel: SongInfoViewModel) {
    StateHeader(
        Icons.Rounded.AutoAwesome,
        "Choose where song info comes from",
        "Inami asks nobody until you do. Then it fills in covers, lyrics and genres.",
    )
    CardActions {
        QuietButton("Choose myself", viewModel::chooseSources)
        PrimaryButton("Use recommended", viewModel::useRecommended)
    }
}

@Composable
private fun MissingBody(card: SongInfoCard.Missing, sheetOpen: Boolean, viewModel: SongInfoViewModel, onOpenMisses: () -> Unit) {
    val haptic = LocalHapticController.current
    BigNumber(card.missing, "of ${songs(card.songs)} ${if (card.missing == 1) "has" else "have"} something missing")
    val kinds = SongInfoKinds.filter(card.byKind::containsKey)
    if (kinds.size > 1) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            kinds.forEach { kind ->
                key(kind) { KindChip(kind, card.byKind.getValue(kind)) { viewModel.openEnrichSheet(EnrichChoice.KINDS, kind) } }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EnrichButton(
            label = "Enrich ${songs(card.missing)}",
            open = sheetOpen,
            onEnrich = {
                haptic.successPulse()
                viewModel.enrichMissing()
            },
            onMore = {
                haptic.sectionOpen()
                viewModel.openEnrichSheet()
            },
        )
        Text(
            "Fills in missing ${kinds.inWords()}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (card.notFound > 0) QuietButton("${songs(card.notFound)} not found", onOpenMisses)
}

@Composable
private fun KindChip(kind: CustomProviderCategory, count: Int, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    AssistChip(
        onClick = {
            haptic.quickClick()
            onClick()
        },
        label = { Text("${kind.shortTitle} ${count.grouped()}", style = MaterialTheme.typography.labelLarge.tabularFigures()) },
        leadingIcon = { Icon(kind.icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        modifier = Modifier.semantics { contentDescription = "Enrich ${listOf(kind).inWords()}, missing in ${songs(count)}" },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EnrichButton(label: String, open: Boolean, onEnrich: () -> Unit, onMore: () -> Unit) {
    val height = SplitButtonDefaults.MediumContainerHeight
    val turn by animateFloatAsState(if (open) 180f else 0f, InamiMotion.current.fastEffects(), label = "enrichChevron")
    SplitButtonLayout(
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = onEnrich,
                shapes = SplitButtonDefaults.leadingButtonShapesFor(height),
                contentPadding = SplitButtonDefaults.leadingButtonContentPaddingFor(height),
                modifier = Modifier.heightIn(min = height),
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(SplitButtonDefaults.leadingButtonIconSizeFor(height)),
                )
                Text(
                    label,
                    style = ButtonDefaults.textStyleFor(height).tabularFigures(),
                    maxLines = 1,
                    modifier = Modifier.padding(start = ButtonDefaults.iconSpacingFor(height)),
                )
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                checked = open,
                onCheckedChange = { onMore() },
                shapes = SplitButtonDefaults.trailingButtonShapesFor(height),
                contentPadding = SplitButtonDefaults.trailingButtonContentPaddingFor(height),
                modifier = Modifier.heightIn(min = height).semantics {
                    contentDescription = "More ways to enrich"
                    stateDescription = if (open) "Expanded" else "Collapsed"
                },
            ) {
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(SplitButtonDefaults.trailingButtonIconSizeFor(height)).rotate(turn),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RunningBody(card: SongInfoCard.Running, viewModel: SongInfoViewModel) {
    if (card.canStop) {
        BigNumber(card.done, if (card.total > 0) "of ${songs(card.total)} enriched" else "Starting")
        val progress by animateFloatAsState(
            targetValue = if (card.total > 0) card.done.toFloat() / card.total else 0f,
            animationSpec = InamiMotion.current.slowEffects(),
            label = "enrichProgress",
        )
        if (card.total > 0) {
            LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        }
    } else {
        StateHeader(icon = null, title = "Enriching one song", detail = null)
    }
    // Songs come and go every few seconds; the card keeps the room it needed before so it doesn't jump.
    val mostActive = remember { intArrayOf(0) }
    mostActive[0] = maxOf(mostActive[0], minOf(ACTIVE_SONGS, card.active.size))
    val slots = if (card.canStop) minOf(mostActive[0], maxOf(card.active.size, card.total - card.done)) else card.active.size
    Column(Modifier.heightIn(min = ActiveRowHeight * slots)) {
        card.active.take(ACTIVE_SONGS).forEach { active ->
            key(active.song.id) {
                ActiveSongRow(active, onSkip = { viewModel.skipSong(active.song.id) }.takeIf { card.canStop })
            }
        }
    }
    if (card.canStop) {
        CardActions {
            QuietButton("Stop", viewModel::stop)
            TonalButton("Pause", viewModel::pause, Icons.Rounded.Pause)
        }
    }
}

@Composable
private fun ActiveSongRow(active: EnrichingSong, onSkip: (() -> Unit)?) {
    val haptic = LocalHapticController.current
    Row(
        Modifier.fillMaxWidth().height(ActiveRowHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SongCover(active.song)
        Column(Modifier.weight(1f)) {
            Text(active.song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                active.step,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onSkip != null) {
            InamiTooltip("Skip this song") {
                IconButton(onClick = { haptic.quickClick(); onSkip() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Skip ${active.song.title}")
                }
            }
        }
    }
}

@Composable
private fun BusyBody(card: SongInfoCard.Busy, viewModel: SongInfoViewModel) {
    val seconds by produceState(secondsUntil(card.resumesAtMillis), card.resumesAtMillis) {
        while (true) {
            value = secondsUntil(card.resumesAtMillis)
            delay(COUNTDOWN_STEP_MS)
        }
    }
    val wait = when {
        seconds <= 0 -> "Trying again now"
        seconds < 100 -> "Trying again in $seconds s"
        else -> "Trying again in ${(seconds + 59) / 60} min"
    }
    StateHeader(icon = null, title = "${card.source ?: "A source"} is busy", detail = "$wait · ${progressText(card.done, card.total)}")
    CardActions {
        QuietButton("Stop", viewModel::stop)
        TonalButton(card.source?.let { "Skip $it" } ?: "Skip it", viewModel::skipBusySources, Icons.Rounded.SkipNext)
    }
}

private fun secondsUntil(millis: Long): Int = ((millis - System.currentTimeMillis() + 999) / 1000).toInt()

@Composable
private fun OfflineBody(card: SongInfoCard.Offline, viewModel: SongInfoViewModel) {
    StateHeader(icon = null, title = "Waiting for a connection", detail = "Goes on by itself · ${progressText(card.done, card.total)}")
    CardActions { QuietButton("Stop", viewModel::stop) }
}

@Composable
private fun PausedBody(title: String, detail: String, viewModel: SongInfoViewModel, failed: Boolean = false) {
    StateHeader(if (failed) Icons.Rounded.PriorityHigh else Icons.Rounded.Pause, title, detail, failed = failed)
    CardActions {
        QuietButton("Stop", viewModel::stop)
        PrimaryButton("Resume", viewModel::resume)
    }
}

@Composable
private fun NotFoundBody(card: SongInfoCard.NotFound, viewModel: SongInfoViewModel, onOpenMisses: () -> Unit) {
    StateHeader(Icons.Rounded.SearchOff, "Done", "${songs(card.notFound)} of ${card.songs.grouped()} ${if (card.notFound == 1) "wasn't" else "weren't"} found")
    CardActions {
        QuietButton("Try again", viewModel::retryMisses)
        TonalButton("See them", onOpenMisses)
    }
}

@Composable
private fun CompleteBody(card: SongInfoCard.Complete, viewModel: SongInfoViewModel) {
    StateHeader(
        Icons.Rounded.DoneAll,
        "Every song has its info",
        "${card.kinds.inWords().replaceFirstChar(Char::uppercase)} for ${songs(card.songs)}",
    )
    CardActions { TonalButton("Enrich everything again…", { viewModel.openEnrichSheet(EnrichChoice.EVERYTHING) }) }
}

private fun progressText(done: Int, total: Int): String = "${done.grouped()} of ${songs(total)} done"

private val ActiveRowHeight = 56.dp
private const val ACTIVE_SONGS = 4
private const val LOADING_DELAY_MS = 200L
private const val COUNTDOWN_STEP_MS = 500L
