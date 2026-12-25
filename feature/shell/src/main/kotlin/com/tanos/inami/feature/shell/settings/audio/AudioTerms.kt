package com.tanos.inami.feature.shell.settings.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow

internal const val AUDIO_TERMS_TITLE = "What the words mean"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioTermsRow() {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsNavigationRow(
        icon = Icons.AutoMirrored.Rounded.MenuBook,
        title = AUDIO_TERMS_TITLE,
        subtitle = stringResource(R.string.settings_bit_perfect_dop_dsd_rate_sacd_level),
        onClick = { open = true },
    )
    if (open) {
        ModalBottomSheet(
            onDismissRequest = { open = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) { AudioTermsContent() }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AudioTermsContent() {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            AUDIO_TERMS_TITLE,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.semantics { heading() },
        )
        AudioTerms.forEach { (term, meaning) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(term, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(meaning, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val AudioTerms = listOf(
    "Bit-perfect" to "The DAC gets exactly the numbers that are in the file. Nothing is louder, softer or converted, " +
        "so the equalizer, volume normalization, Skip silence and crossfade pause.",
    "Sample rate and bit depth" to "96/24 means 96,000 measurements a second with 24 bits each. A CD is 44.1/16.",
    "Resampling" to "Converting a song to another sample rate, when the output can't play its own. Inami uses libsoxr, a very exact converter.",
    "Float decoding" to "MP3, AAC and similar files can hold peaks above full level. Decoding them in float keeps those peaks from turning into crackles.",
    "DSD" to "Another way to store music, used on SACDs. DSD64 is the SACD rate; DSD128 and DSD256 are twice and four times that.",
    "DoP" to "Carries DSD to the DAC untouched, packed as normal audio. The DAC has to understand it, and it always plays at full level. " +
        "DSD64, DSD128 and DSD256 need a DAC that runs 176.4, 352.8 or 705.6 kHz.",
    "SACD level" to "DSD is usually recorded 6 dB quieter than other music. This setting makes up for it when DSD is converted.",
)
