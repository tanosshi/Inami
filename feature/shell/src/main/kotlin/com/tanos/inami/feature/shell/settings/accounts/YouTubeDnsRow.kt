package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.ChoiceRow
import com.tanos.inami.model.DnsService
import com.tanos.inami.network.http.ProviderDns
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull

internal enum class DnsCheck { NONE, ASKING, ANSWERS, SILENT }

@HiltViewModel
internal class YouTubeDnsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val dns: Optional<ProviderDns>,
) : ViewModel() {
    private val mutableCheck = MutableStateFlow(DnsCheck.NONE)
    val check: StateFlow<DnsCheck> = mutableCheck.asStateFlow()
    private var asking: Job? = null

    fun choose(service: DnsService) {
        viewModelScope.launch { settings.setYouTubeDns(service) }
        ask(service)
    }

    fun ask(service: DnsService) {
        asking?.cancel()
        val provider = dns.getOrNull()
        if (service == DnsService.PHONE || provider == null) {
            mutableCheck.value = DnsCheck.NONE
            return
        }
        mutableCheck.value = DnsCheck.ASKING
        asking = viewModelScope.launch {
            mutableCheck.value = if (provider.answers(service)) DnsCheck.ANSWERS else DnsCheck.SILENT
        }
    }
}

@Composable
internal fun YouTubeDnsRow(service: DnsService, viewModel: YouTubeDnsViewModel = hiltViewModel()) {
    val check by viewModel.check.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { if (check == DnsCheck.NONE) viewModel.ask(service) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceRow(
            title = stringResource(R.string.settings_dns_for_youtube),
            subtitle = if (service == DnsService.PHONE) {
                stringResource(R.string.settings_dns_off_description)
            } else {
                stringResource(R.string.settings_dns_on_description, service.label)
            },
            options = DnsService.entries,
            selected = service,
            label = { it.label },
            onSelect = viewModel::choose,
        )
        DnsCheckLine(service, check, onRetry = { viewModel.ask(service) })
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DnsCheckLine(service: DnsService, check: DnsCheck, onRetry: () -> Unit) {
    val haptic = LocalHapticController.current
    AnimatedContent(check, transitionSpec = InamiMotion.current.crossfade(), label = "dnsCheck") { shown ->
        if (shown == DnsCheck.NONE) return@AnimatedContent
        Row(
            Modifier.heightIn(min = 40.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                when (shown) {
                    DnsCheck.ASKING -> LoadingIndicator(Modifier.size(24.dp))
                    DnsCheck.ANSWERS -> Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    else -> Icon(Icons.Rounded.PriorityHigh, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                stringResource(
                    when (shown) {
                        DnsCheck.ASKING -> R.string.settings_dns_asking
                        DnsCheck.ANSWERS -> R.string.settings_dns_answers
                        else -> R.string.settings_dns_silent
                    },
                    service.label,
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (shown == DnsCheck.SILENT) {
                FilledTonalButton(onClick = { haptic.quickClick(); onRetry() }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.settings_dns_try_again))
                }
            }
        }
    }
}
