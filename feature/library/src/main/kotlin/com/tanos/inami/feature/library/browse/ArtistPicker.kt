package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.Artist
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Opens an artist's page by name, also for artists the library does not hold. Null where no such page can open. */
val LocalOpenArtistByName = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Opens the full page of a song that is only online. Null where no such page can open. */
val LocalOpenOnlineProperties = staticCompositionLocalOf<((Song) -> Unit)?> { null }

/** One artist a credit can lead to; [together] marks the whole "A & B" credit, for duos billed under both names. */
internal data class CreditedAct(val name: String, val together: Boolean = false)

private val UnknownArtists = setOf("unknown", "<unknown>", "unknown artist", "various artists")
private val GuestCredit = Regex("""\s(?:feat\.?|ft\.?|featuring|x|as)\s|;""", RegexOption.IGNORE_CASE)

/**
 * The artists behind [credit], in order. "Simon & Garfunkel" reads like two artists but is one act, and nothing in the
 * text tells the two apart, so an "&" credit also offers its whole name.
 */
internal fun creditedActs(credit: String): List<CreditedAct> {
    val names = ArtistCredit.split(credit)
        .filterNot { it.lowercase() in UnknownArtists }
        .distinctBy { it.lowercase() }
    if (names.size < 2) return names.map(::CreditedAct)
    val whole = credit.trim()
    val mayBeOneAct = '&' in whole && !GuestCredit.containsMatchIn(whole)
    return names.map(::CreditedAct) + if (mayBeOneAct) listOf(CreditedAct(whole, together = true)) else emptyList()
}

/** The library's artist called [name]; failing that, the one whose credit starts with that name. */
internal fun List<Artist>.namedLike(name: String): Artist? {
    val wanted = TrackMatching.normalize(name)
    return firstOrNull { TrackMatching.normalize(it.name) == wanted }
        ?: firstOrNull { TrackMatching.normalize(ArtistCredit.primary(it.name)) == wanted }
}

@HiltViewModel
internal class ArtistPickerViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
) : ViewModel() {
    suspend fun libraryArtists(acts: List<CreditedAct>): Map<CreditedAct, Artist> {
        val artists = musicRepository.observeArtists().first().associateBy { TrackMatching.normalize(it.name) }
        return buildMap {
            acts.forEach { act -> artists[TrackMatching.normalize(act.name)]?.let { put(act, it) } }
        }
    }
}

/** Opens the artist of a credit at once, or asks which one when it names several. Needs an [ArtistPickerHost]. */
@Stable
class ArtistCreditOpener internal constructor(
    private val onOpenArtist: (String) -> Unit,
    private val picking: MutableState<String?>,
) {
    internal val credit: String? get() = picking.value

    fun open(credit: String) {
        val acts = creditedActs(credit)
        if (acts.size > 1) picking.value = credit else acts.firstOrNull()?.let { onOpenArtist(it.name) }
    }

    internal fun pick(name: String) {
        picking.value = null
        onOpenArtist(name)
    }

    internal fun dismiss() {
        picking.value = null
    }
}

@Composable
fun rememberArtistCreditOpener(onOpenArtist: (String) -> Unit): ArtistCreditOpener {
    val open by rememberUpdatedState(onOpenArtist)
    val picking = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(picking) { ArtistCreditOpener({ open(it) }, picking) }
}

@Composable
fun ArtistPickerHost(opener: ArtistCreditOpener) {
    opener.credit?.let { credit ->
        ArtistPickerSheet(credit = credit, onPick = opener::pick, onDismiss = opener::dismiss)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistPickerSheet(
    credit: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val viewModel: ArtistPickerViewModel = hiltViewModel()
    val acts = remember(credit) { creditedActs(credit) }
    val haptic = LocalHapticController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var picked by remember(credit) { mutableStateOf<CreditedAct?>(null) }
    // Null until the library answered; the names are usable before that.
    var library by remember(credit) { mutableStateOf<Map<CreditedAct, Artist>?>(null) }
    LaunchedEffect(credit) {
        library = try {
            viewModel.libraryArtists(acts)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyMap()
        }
    }
    LaunchedEffect(Unit) { haptic.sectionOpen() }

    ModalBottomSheet(
        onDismissRequest = {
            if (picked == null) {
                haptic.sectionClose()
                onDismiss()
            }
        },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Text(
                text = "Choose an artist",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier
                    .padding(start = 8.dp, end = 8.dp, bottom = 16.dp)
                    .semantics { heading() },
            )
            Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                acts.forEachIndexed { index, act ->
                    val artist = library?.get(act)
                    ArtistPickerRow(
                        act = act,
                        artist = artist,
                        detail = when {
                            act.together -> "As one act"
                            library == null -> " "
                            artist == null -> "Not in your library"
                            artist.trackCount == 1 -> "1 song in your library"
                            else -> "${artist.trackCount} songs in your library"
                        },
                        index = index,
                        count = acts.size,
                        selected = picked == act,
                        onClick = {
                            if (picked == null) {
                                picked = act
                                haptic.quickClick()
                                scope.launch { sheetState.hide() }.invokeOnCompletion { onPick(act.name) }
                            }
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ArtistPickerRow(
    act: CreditedAct,
    artist: Artist?,
    detail: String,
    index: Int,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    // The artist billed first keeps the scalloped portrait, so the order of the credit stays readable.
    val portraitShape = if (index == 0) MaterialShapes.Cookie9Sided.toShape() else cardShapes.large
    SegmentedListItem(
        index = index,
        count = count,
        onClick = onClick,
        containerColor = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
        onClickLabel = "Open artist",
    ) {
        ArtistPortrait(artist?.imageUri, act.together, portraitShape)
        Column(Modifier.weight(1f)) {
            Text(
                text = act.name,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            tint = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun ArtistPortrait(imageUri: String?, together: Boolean, shape: Shape) {
    val placeholder: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(if (together) Icons.Rounded.Group else Icons.Rounded.Person, contentDescription = null)
            }
        }
    }
    ArtworkImage(
        model = imageUri?.takeIf(String::isNotBlank),
        contentDescription = null,
        modifier = Modifier.size(56.dp),
        shape = shape,
        fallbackIcon = placeholder,
    )
}
