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
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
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
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.splitButtonLeadingShapes
import com.tanos.inami.designsystem.theme.splitButtonTrailingShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.model.CustomProviderCategory
import kotlinx.coroutines.delay

internal const val STATUS_CARD_TITLE = "Enrich your songs"

private val CardShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = 32.dp, bottomEnd = 12.dp)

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
                    is SongInfoCard.Paused -> PausedBody(stringResource(R.string.settings_paused), progressText(shown.done, shown.total), viewModel)
                    is SongInfoCard.Stopped ->
                        PausedBody(stringResource(R.string.settings_stopped_early), "${shown.reason} · ${progressText(shown.done, shown.total)}", viewModel, failed = true)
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
        StateHeader(icon = null, title = stringResource(R.string.settings_your_music_is_being_added), detail = stringResource(R.string.settings_you_can_enrich_it_as_soon_as))
        return
    }
    StateHeader(Icons.Rounded.LibraryMusic, stringResource(R.string.settings_add_music_first), stringResource(R.string.settings_then_inami_can_fill_in_covers_lyrics))
    CardActions {
        PrimaryButton(stringResource(R.string.settings_open_library), onOpenLibrary)
    }
}

@Composable
private fun NoSourcesBody(viewModel: SongInfoViewModel) {
    StateHeader(
        Icons.Rounded.AutoAwesome,
        stringResource(R.string.settings_choose_where_song_info_comes_from),
        stringResource(R.string.settings_inami_asks_nobody_until_you_do_then),
    )
    CardActions {
        QuietButton(stringResource(R.string.settings_choose_myself), viewModel::chooseSources)
        PrimaryButton(stringResource(R.string.settings_use_recommended), viewModel::useRecommended)
    }
}

@Composable
private fun MissingBody(card: SongInfoCard.Missing, sheetOpen: Boolean, viewModel: SongInfoViewModel, onOpenMisses: () -> Unit) {
    val haptic = LocalHapticController.current
    BigNumber(card.missing, stringResource(R.string.settings_of_something_missing, songs(card.songs), if (card.missing == 1) "has" else "have"))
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
            label = stringResource(R.string.settings_enrich_2, songs(card.missing)),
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
            stringResource(R.string.settings_fills_in_missing, kinds.inWords()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (card.notFound > 0) QuietButton(stringResource(R.string.settings_not_found_2, songs(card.notFound)), onOpenMisses)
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
                shapes = splitButtonLeadingShapes(height),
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
                shapes = splitButtonTrailingShapes(height),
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
        BigNumber(card.done, if (card.total > 0) stringResource(R.string.settings_of_enriched, songs(card.total)) else stringResource(R.string.settings_starting_3))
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
        StateHeader(icon = null, title = stringResource(R.string.settings_enriching_one_song), detail = null)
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
            QuietButton(stringResource(R.string.settings_stop), viewModel::stop)
            TonalButton(stringResource(R.string.settings_pause), viewModel::pause, Icons.Rounded.Pause)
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
            InamiTooltip(stringResource(R.string.settings_skip_this_song)) {
                IconButton(onClick = { haptic.quickClick(); onSkip() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(R.string.settings_skip, active.song.title))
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
        seconds <= 0 -> stringResource(R.string.settings_trying_again_now)
        seconds < 100 -> stringResource(R.string.settings_trying_again_in_s, seconds)
        else -> stringResource(R.string.settings_trying_again_in_min, (seconds + 59) / 60)
    }
    StateHeader(icon = null, title = stringResource(R.string.settings_is_busy, card.source ?: "A source"), detail = "$wait · ${progressText(card.done, card.total)}")
    CardActions {
        QuietButton(stringResource(R.string.settings_stop), viewModel::stop)
        TonalButton(card.source?.let { stringResource(R.string.settings_skip, it) } ?: stringResource(R.string.settings_skip_it), viewModel::skipBusySources, Icons.Rounded.SkipNext)
    }
}

private fun secondsUntil(millis: Long): Int = ((millis - System.currentTimeMillis() + 999) / 1000).toInt()

@Composable
private fun OfflineBody(card: SongInfoCard.Offline, viewModel: SongInfoViewModel) {
    StateHeader(icon = null, title = stringResource(R.string.settings_waiting_for_a_connection), detail = stringResource(R.string.settings_goes_on_by_itself, progressText(card.done, card.total)))
    CardActions { QuietButton(stringResource(R.string.settings_stop), viewModel::stop) }
}

@Composable
private fun PausedBody(title: String, detail: String, viewModel: SongInfoViewModel, failed: Boolean = false) {
    StateHeader(if (failed) Icons.Rounded.PriorityHigh else Icons.Rounded.Pause, title, detail, failed = failed)
    CardActions {
        QuietButton(stringResource(R.string.settings_stop), viewModel::stop)
        PrimaryButton(stringResource(R.string.settings_resume), viewModel::resume)
    }
}

@Composable
private fun NotFoundBody(card: SongInfoCard.NotFound, viewModel: SongInfoViewModel, onOpenMisses: () -> Unit) {
    StateHeader(Icons.Rounded.SearchOff, stringResource(R.string.shell_done), stringResource(R.string.settings_of_found, songs(card.notFound), card.songs.grouped(), if (card.notFound == 1) "wasn't" else "weren't"))
    CardActions {
        QuietButton(stringResource(R.string.shell_try_again), viewModel::retryMisses)
        TonalButton(stringResource(R.string.settings_see_them), onOpenMisses)
    }
}

@Composable
private fun CompleteBody(card: SongInfoCard.Complete, viewModel: SongInfoViewModel) {
    StateHeader(
        Icons.Rounded.DoneAll,
        stringResource(R.string.settings_every_song_has_its_info),
        "${card.kinds.inWords().replaceFirstChar(Char::uppercase)} for ${songs(card.songs)}",
    )
    CardActions { TonalButton(stringResource(R.string.settings_enrich_everything_again), { viewModel.openEnrichSheet(EnrichChoice.EVERYTHING) }) }
}

private fun progressText(done: Int, total: Int): String = "${done.grouped()} of ${songs(total)} done"

private val ActiveRowHeight = 56.dp
private const val ACTIVE_SONGS = 4
private const val LOADING_DELAY_MS = 200L
private const val COUNTDOWN_STEP_MS = 500L
