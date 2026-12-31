package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Earbuds
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.autoeq.AutoEqDevice
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.openSafely
import com.tanos.inami.model.CornerPart
import kotlinx.coroutines.launch

private const val AUTO_EQ_SITE = "https://autoeq.app/"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AutoEqSheet(
    detectedName: String?,
    onApply: (label: String, profileText: String) -> Unit,
    onDismiss: () -> Unit,
    viewModel: AutoEqViewModel = hiltViewModel(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticController.current
    val focus = LocalFocusManager.current
    val uriHandler = LocalUriHandler.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    LaunchedEffect(viewModel) { viewModel.open(detectedName) }
    LaunchedEffect(state.applied) {
        val applied = state.applied ?: return@LaunchedEffect
        haptic.successPulse()
        focus.clearFocus()
        // Hide first: clearing the request would cancel this effect and the profile would never land.
        sheetState.hide()
        viewModel.consumeApplied()
        onApply(applied.label, applied.text)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_autoeq_profiles), style = MaterialTheme.typography.headlineSmallEmphasized)
                    Text(
                        stringResource(R.string.settings_measured_corrections_for_your_headphones),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                InamiTooltip(stringResource(R.string.shell_close)) {
                    IconButton(onClick = { haptic.quickClick(); close() }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.shell_close))
                    }
                }
            }

            Spacer(Modifier.size(16.dp))

            TextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                placeholder = { Text(stringResource(R.string.settings_search_headphones_or_earbuds)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    AnimatedVisibility(
                        visible = state.query.isNotEmpty(),
                        enter = fadeIn(motion.effects()),
                        exit = fadeOut(motion.effects()),
                    ) {
                        InamiTooltip(stringResource(R.string.settings_clear_search)) {
                            IconButton(onClick = { viewModel.setQuery("") }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.settings_clear_search))
                            }
                        }
                    }
                },
                singleLine = true,
                shape = partShape(CornerPart.BUTTON),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            )

            val shownError = rememberLastShown(state.error)
            AnimatedVisibility(
                visible = state.error != null && state.indexReady,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                Text(
                    text = shownError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }

            AnimatedContent(
                targetState = when {
                    state.loadingIndex -> AutoEqStage.Loading
                    state.error != null && !state.indexReady -> AutoEqStage.Failed
                    state.matches.isNotEmpty() -> AutoEqStage.Matches
                    else -> AutoEqStage.Idle
                },
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.96f)) togetherWith
                        fadeOut(motion.fastEffects())
                },
                label = "autoEqStage",
                modifier = Modifier.fillMaxWidth(),
            ) { stage ->
                when (stage) {
                    AutoEqStage.Loading -> Box(
                        Modifier.fillMaxWidth().padding(vertical = 56.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingIndicator(
                            modifier = Modifier
                                .size(48.dp)
                                .semantics { stateDescription = "Loading the AutoEq catalogue" },
                        )
                    }
                    AutoEqStage.Failed -> InamiErrorState(
                        message = state.error ?: stringResource(R.string.settings_couldnt_reach_autoeq_app),
                        actionLabel = stringResource(R.string.shell_try_again),
                        onAction = viewModel::retry,
                        compact = true,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    )
                    AutoEqStage.Matches -> MatchList(
                        matches = state.matches,
                        applyingLabel = state.applyingLabel,
                        onApply = viewModel::apply,
                    )
                    AutoEqStage.Idle -> InamiEmptyState(
                        message = if (state.query.isBlank()) stringResource(R.string.settings_search_autoeq) else stringResource(R.string.settings_no_match_for, state.query.trim()),
                        hint = if (state.query.isBlank()) {
                            state.detectedName?.let { stringResource(R.string.settings_your_output_is_type_a_model_to, it) }
                                ?: stringResource(R.string.settings_type_a_model_name_to_see_its)
                        } else {
                            stringResource(R.string.settings_try_the_brand_and_model_together_or)
                        },
                        icon = Icons.Rounded.SearchOff,
                        compact = true,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 4.dp).navigationBarsPadding(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.settings_profiles_from_autoeq),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { haptic.quickClick(); uriHandler.openSafely(AUTO_EQ_SITE) },
                    shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_open_autoeq_app)) }
            }
        }
    }
}

private enum class AutoEqStage { Loading, Failed, Matches, Idle }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MatchList(
    matches: List<AutoEqDevice>,
    applyingLabel: String?,
    onApply: (AutoEqDevice) -> Unit,
) {
    val haptic = LocalHapticController.current
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 460.dp),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(matches, key = AutoEqDevice::path) { device ->
            val applying = applyingLabel == device.label
            Surface(
                onClick = {
                    haptic.quickClick()
                    onApply(device)
                },
                enabled = applyingLabel == null,
                shape = cardShapes.large,
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { stateDescription = "${device.form} · ${device.source}" },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.secondaryContainer, badgeShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (device.form == "Over-ear") Icons.Filled.Headphones else Icons.Filled.Earbuds,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            device.label,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${device.form} · ${device.source}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (applying) {
                        LoadingIndicator(
                            modifier = Modifier
                                .size(24.dp)
                                .semantics { stateDescription = "Downloading profile" },
                        )
                    } else {
                        Text(
                            stringResource(R.string.settings_apply),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}
