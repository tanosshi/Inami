package com.tanos.inami.feature.library.home.styles

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.coroutineScope
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.util.fontScaledHeight
import com.tanos.inami.feature.library.R
import com.tanos.inami.feature.library.insight.InsightFormat
import com.tanos.inami.feature.library.model.UiState
import java.time.LocalDateTime
import kotlinx.coroutines.launch

/** The listener's own part of a sentence, with the cover that goes with it. */
@Immutable
internal class SentenceValue(val text: String, val cover: BlockCover? = null)

@Composable
private fun rememberSentenceValues(top: HomeTop): Map<SentenceFact, SentenceValue> {
    val state = top.data.state
    val highlights = top.data.highlights
    return remember(top.lead, top.mix, state.topArtists, state.genreTags, highlights) {
        buildMap {
            fun song(fact: SentenceFact, cover: BlockCover) = put(fact, SentenceValue(spokenTitle(cover.title), cover))
            val last = top.lead?.takeIf { state.quickPicks.isNotEmpty() }
            last?.let { song(SentenceFact.LAST, it) }
            top.mix.firstOrNull { it.key != last?.key && spokenTitle(it.title) != last?.let { song -> spokenTitle(song.title) } }
                ?.let { song(SentenceFact.PICK, it) }
            val artists = if (state.artistsRanked) state.topArtists.filter { it.playCount > 0 } else emptyList()
            listOf(SentenceFact.ARTIST, SentenceFact.SECOND).zip(artists).forEach { (fact, artist) ->
                val cover = BlockCover("artist-${artist.id}", artist.name, "", artist.artworkUri, { top.data.actions.onArtistClick(artist.id) }, round = true)
                put(fact, SentenceValue(spokenTitle(artist.name), cover))
            }
            state.genreTags.filter { it.playCount > 0 }.maxByOrNull { it.playCount }?.let { put(SentenceFact.GENRE, SentenceValue(it.name)) }
            (highlights?.week as? UiState.Content)?.data?.let { put(SentenceFact.WEEK, SentenceValue(InsightFormat.duration(it.listenedMs))) }
            (highlights?.unheard as? UiState.Content)?.data?.takeIf { it.count > 1 }
                ?.let { put(SentenceFact.UNHEARD, SentenceValue(InsightFormat.count(it.count))) }
        }
    }
}

/** Home says what you could hear, straight on the page and with the covers inside the text. */
@Composable
internal fun SentenceHero(top: HomeTop, deck: HomeSentenceDeck?, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val values = rememberSentenceValues(top)
    val known = values.keys
    var sentence by remember { mutableStateOf<HomeSentence?>(null) }
    // Coming back to the app later in the day is a new visit.
    LifecycleResumeEffect(deck, known, resources) {
        val drawing = lifecycle.coroutineScope.launch { deck?.draw(resources, LocalDateTime.now(), known)?.let { sentence = it } }
        onPauseOrDispose { drawing.cancel() }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        AnimatedContent(
            sentence,
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            transitionSpec = InamiMotion.current.crossfade(),
            contentKey = { it?.id },
            label = "homeSentence",
        ) { shown ->
            // Until the first one is drawn the page keeps the room of a middling sentence.
            if (shown == null || !known.containsAll(shown.needs)) Spacer(Modifier.fillMaxWidth().height(208.dp)) else SentenceText(shown, values)
        }
        SentenceButtons(top, sentence?.needs.orEmpty(), values, Modifier.widthIn(max = MaxSingleWidth))
    }
}

@Composable
private fun SentenceText(sentence: HomeSentence, values: Map<SentenceFact, SentenceValue>) {
    val pieces = remember(sentence) { sentence.pieces() }
    val plain = pieces.joinToString("") { piece ->
        when (piece) {
            is SentencePiece.Words -> piece.text
            is SentencePiece.Fact -> values[piece.fact]?.text.orEmpty()
        }
    }
    val type = MaterialTheme.typography
    val base = when {
        plain.length <= 40 -> type.displayLargeEmphasized
        plain.length <= 84 -> type.displayMediumEmphasized
        plain.length <= 124 -> type.displaySmallEmphasized
        else -> type.headlineLargeEmphasized
    }
    // Text this large has already grown; at the biggest font settings it would only break words.
    val scale = LocalDensity.current.fontScale
    val style = if (scale > 1.3f) base.copy(fontSize = base.fontSize * (1.3f / scale)) else base
    val text = buildAnnotatedString {
        pieces.forEach { piece ->
            when (piece) {
                is SentencePiece.Words -> append(piece.text)
                is SentencePiece.Fact -> values[piece.fact]?.let { value ->
                    val name = value.text
                    val gap = name.indexOf(' ')
                    when {
                        value.cover == null -> append(name)
                        // The cover sits inside the name, on the same line as its first word.
                        gap > 0 -> {
                            append(name.substring(0, gap))
                            append("\u00A0")
                            appendInlineContent(piece.fact.name, "\uFFFC")
                            append(name.substring(gap))
                        }
                        // An object character, so a line may break before the cover but never between cover and name.
                        else -> {
                            appendInlineContent(piece.fact.name, "\uFFFC")
                            append("\u2060")
                            append(name)
                        }
                    }
                }
            }
        }
    }
    val covers = sentence.needs.mapNotNull { fact ->
        val value = values[fact] ?: return@mapNotNull null
        val cover = value.cover ?: return@mapNotNull null
        // Inside a name the spaces around it are room enough.
        val width = if (' ' in value.text) 1.em else 1.2.em
        fact.name to InlineTextContent(Placeholder(width, 1.em, PlaceholderVerticalAlign.TextCenter)) {
            CoverTile(
                cover,
                if (cover.round) CircleShape else cardShape(16.dp),
                Modifier.fillMaxHeight().aspectRatio(1f).graphicsLayer { rotationZ = if (cover.round) 0f else TiltDegrees },
            )
        }
    }.toMap()
    // The first word of a name shares its line with the cover, everything else stands on its own.
    val units = remember(plain, values, sentence) {
        plain.split(' ').map { it to false } +
            sentence.needs.mapNotNull { fact -> values[fact]?.takeIf { it.cover != null }?.let { it.text.substringBefore(' ') to true } }
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints {
        val room = constraints.maxWidth
        val fitted = remember(units, style, room, density) { style.fitting(units, room, measurer, density) }
        Text(
            text,
            Modifier.semantics {
                heading()
                contentDescription = plain
            },
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = fitted.copy(lineHeight = 1.16.em, lineBreak = LineBreak.Heading, textDirection = TextDirection.Content),
            inlineContent = covers,
        )
    }
}

/** This style, or a smaller one when a word, together with its cover, is wider than the page. */
private fun TextStyle.fitting(units: List<Pair<String, Boolean>>, room: Int, measurer: TextMeasurer, density: Density): TextStyle {
    val cover = with(density) { fontSize.toPx() } * CoverRoomEm
    val widest = units.maxOf { (word, covered) -> measurer.measure(word, this, softWrap = false, maxLines = 1).size.width + if (covered) cover else 0f }
    return if (widest <= room) this else copy(fontSize = fontSize * (room / widest * 0.98f))
}

/** The cover, and the space between it and the name. */
private const val CoverRoomEm = 1.5f

private const val TiltDegrees = -6f

@Composable
private fun SentenceButtons(top: HomeTop, needs: Set<SentenceFact>, values: Map<SentenceFact, SentenceValue>, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    // The button starts the first song the sentence names, so what it says is what plays.
    val named = needs.filter { it == SentenceFact.LAST || it == SentenceFact.PICK }.minByOrNull { it.ordinal }
    val cover = named?.let { values[it]?.cover }
    val goOn = named == SentenceFact.LAST
    val label = stringResource(if (goOn) R.string.home_sentence_go_on else R.string.home_sentence_play)
    val height = fontScaledHeight(84.dp, 28.sp)
    val large = LocalDensity.current.fontScale > 1.3f
    val main: @Composable (Modifier) -> Unit = { size ->
        BlockButton(
            BlockAction(label, Icons.Rounded.PlayArrow, busy = cover?.resolving == true) { if (cover != null) cover.onClick() else top.playMix() },
            colors.primary, colors.onPrimary,
            size.height(height),
            corner = 42.dp,
            text = label,
        )
    }
    val others: @Composable RowScope.() -> Unit = {
        BlockButton(
            BlockAction(stringResource(R.string.home_big_button_title), Icons.Rounded.Shuffle) { top.playMix() },
            colors.surfaceContainerLowest, colors.onSurface,
            Modifier.weight(1f).height(height),
            corner = 28.dp,
        )
        BlockButton(
            BlockAction(stringResource(R.string.home_shortcut_favourites), Icons.Rounded.Favorite) { top.data.actions.onOpenFavourites() },
            colors.tertiaryContainer, colors.onTertiaryContainer,
            Modifier.weight(1f).height(height),
            corner = 42.dp,
        )
    }
    // With large text the words need the whole width.
    Column(modifier, verticalArrangement = Arrangement.spacedBy(BlockGap)) {
        if (large) main(Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(BlockGap)) {
            if (!large) main(Modifier.weight(2f))
            others()
        }
    }
}
