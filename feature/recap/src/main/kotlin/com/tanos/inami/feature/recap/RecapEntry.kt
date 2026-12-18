package com.tanos.inami.feature.recap

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.recap.deck.RecapFormat
import com.tanos.inami.feature.recap.ui.ContourText
import com.tanos.inami.feature.recap.ui.RecapShapes
import com.tanos.inami.feature.recap.ui.displayStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Month
import javax.inject.Inject

data class RecapTeaser(val year: Int, val msPlayed: Long, val plays: Int, val topArtist: String?)

data class RecapEntryState(val years: List<Int> = emptyList(), val teaser: RecapTeaser? = null)

@HiltViewModel
class RecapEntryViewModel @Inject constructor(
    private val playStats: PlayStatsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(RecapEntryState())
    val state: StateFlow<RecapEntryState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = try {
                val years = playStats.recapYears()
                RecapEntryState(years, teaser(years))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                RecapEntryState()
            }
        }
    }

    private suspend fun teaser(years: List<Int>): RecapTeaser? {
        val today = LocalDate.now()
        val year = when (today.month) {
            Month.DECEMBER -> today.year
            Month.JANUARY -> today.year - 1
            else -> return null
        }
        if (year !in years) return null
        val recap = playStats.recap(year, limit = 1)
        if (recap.totals.plays < TEASER_MIN_PLAYS) return null
        return RecapTeaser(year, recap.totals.msPlayed, recap.totals.plays, recap.topArtists.firstOrNull()?.name)
    }

    private companion object {
        const val TEASER_MIN_PLAYS = 20
    }
}

@Composable
fun RecapHomeCard(modifier: Modifier = Modifier, viewModel: RecapEntryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val teaser = state.teaser ?: return
    val context = LocalContext.current
    RecapSeasonCard(teaser, onOpen = { context.startActivity(RecapActivity.intent(context, teaser.year)) }, modifier = modifier)
}

@Composable
fun RecapSeasonCard(teaser: RecapTeaser, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 20.dp else 48.dp, InamiMotion.current.fastSpatial(), label = "recapCardCorner")
    val shape = RoundedCornerShape(topStart = corner, topEnd = 12.dp, bottomEnd = 12.dp, bottomStart = 12.dp)
    val open = {
        haptic.quickClick()
        onOpen()
    }
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.primaryContainer)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = open)
            .heightIn(min = 176.dp),
    ) {
        ContourText(
            text = teaser.year.toString(),
            style = displayStyle(120, FontWeight.Black, tracking = -0.04f),
            bands = listOf(scheme.primary, scheme.tertiaryContainer, scheme.tertiary),
            fill = scheme.primaryContainer,
            band = 4.dp,
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = 96.dp, y = 36.dp),
        )
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = if (teaser.year == LocalDate.now().year) "Your ${teaser.year}, so far" else "Your ${teaser.year}, replayed",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                color = scheme.onPrimaryContainer,
            )
            Text(
                text = buildString {
                    append(RecapFormat.listeningText(teaser.msPlayed))
                    teaser.topArtist?.let { append(" · led by ").append(it) }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(0.7f),
            )
            Spacer(Modifier.height(6.dp))
            FilledTonalButton(
                onClick = open,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = scheme.primary, contentColor = scheme.onPrimary),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Open")
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            }
        }
    }
}

@Composable
fun RecapYearsRow(modifier: Modifier = Modifier, viewModel: RecapEntryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.years.isEmpty()) return
    val context = LocalContext.current
    RecapYearsEntry(state.years, onOpen = { context.startActivity(RecapActivity.intent(context)) }, modifier = modifier)
}

@Composable
fun RecapYearsEntry(years: List<Int>, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val latest = years.firstOrNull() ?: return
    val haptic = LocalHapticController.current
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button) {
                haptic.quickClick()
                onOpen()
            }
            .background(scheme.surfaceContainer)
            .heightIn(min = 72.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RecapShapes.cookie).background(scheme.tertiaryContainer), contentAlignment = Alignment.Center) {
            Text(
                "'${latest % 100}",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = scheme.onTertiaryContainer,
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("Year in review", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = scheme.onSurface)
            Text(
                if (years.size > 1) "${years.size} years of listening" else "Your $latest in music",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = scheme.onSurfaceVariant)
    }
}
