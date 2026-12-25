package com.tanos.inami.feature.shell.settings

import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.LastFmAccessState
import com.tanos.inami.model.LastFmKeyCheck
import com.tanos.inami.model.LastFmKeyProblem
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class LastFmKeyField { KEY, SECRET }

internal sealed interface LastFmKeySaveState {
    data object Idle : LastFmKeySaveState
    data object Checking : LastFmKeySaveState
    data object Saved : LastFmKeySaveState
    data class Rejected(val field: LastFmKeyField?, val message: String) : LastFmKeySaveState
}

@HiltViewModel
class LastFmAccessViewModel @Inject constructor(
    private val repository: LastFmAccessRepository,
) : ViewModel() {
    val access: StateFlow<LastFmAccessState> = repository.state

    private val _save = MutableStateFlow<LastFmKeySaveState>(LastFmKeySaveState.Idle)
    internal val save: StateFlow<LastFmKeySaveState> = _save.asStateFlow()
    private var saveJob: Job? = null
    private var actionJob: Job? = null

    fun saveOwnKey(apiKey: String, sharedSecret: String) {
        if (saveJob?.isActive == true) return
        _save.value = LastFmKeySaveState.Checking
        saveJob = viewModelScope.launch {
            _save.value = when (val check = repository.useOwnKey(apiKey, sharedSecret)) {
                LastFmKeyCheck.Saved -> LastFmKeySaveState.Saved
                LastFmKeyCheck.InvalidKey -> LastFmKeySaveState.Rejected(LastFmKeyField.KEY, "Last.fm doesn't know this key")
                LastFmKeyCheck.Suspended -> LastFmKeySaveState.Rejected(LastFmKeyField.KEY, "Last.fm suspended this key")
                LastFmKeyCheck.BadSecret -> LastFmKeySaveState.Rejected(LastFmKeyField.SECRET, "This secret doesn't belong to the key")
                LastFmKeyCheck.Unreachable -> LastFmKeySaveState.Rejected(null, "Couldn't reach Last.fm. Check the connection and try again.")
                is LastFmKeyCheck.Failed -> LastFmKeySaveState.Rejected(null, check.message)
            }
        }
    }

    fun cancelSave() {
        saveJob?.cancel()
        _save.value = LastFmKeySaveState.Idle
    }

    fun clearRejection() {
        if (_save.value is LastFmKeySaveState.Rejected) _save.value = LastFmKeySaveState.Idle
    }

    fun useBuiltInKey() = single { repository.useBuiltInKey() }

    fun resume() = single { repository.resume() }

    private fun single(block: suspend () -> Unit) {
        if (actionJob?.isActive == true) return
        actionJob = viewModelScope.launch { block() }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LastFmAccessNotices(
    access: LastFmAccessState,
    onAddKey: () -> Unit,
    onResume: () -> Unit,
) {
    val motion = InamiMotion.current
    val now = rememberNowUntil(access.pausedUntilMs)
    val paused = access.isPaused(now)
    AnimatedVisibility(
        visible = access.keyProblem != null,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
            access.keyProblem?.let { problem -> KeyProblemNotice(problem, access.usingOwnKey, onAddKey) }
        }
    }
    AnimatedVisibility(
        visible = paused,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) { PauseNotice(access, onResume) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun KeyProblemNotice(problem: LastFmKeyProblem, usingOwnKey: Boolean, onAddKey: () -> Unit) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = NoticeShape,
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                ShapeBadge(MaterialShapes.Cookie9Sided, colors.error) {
                    Icon(Icons.Rounded.Key, contentDescription = null, tint = colors.onError)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(problem.title(), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(problem.body(usingOwnKey), style = MaterialTheme.typography.bodyMedium)
                }
            }
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = {
                    haptic.quickClick()
                    onAddKey()
                },
                modifier = Modifier.fillMaxWidth().height(height),
                shapes = buttonShapesFor(height),
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                Text(
                    if (usingOwnKey && problem != LastFmKeyProblem.MISSING) stringResource(R.string.settings_fix_my_key) else stringResource(R.string.settings_add_my_own_key),
                    style = ButtonDefaults.textStyleFor(height),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PauseNotice(access: LastFmAccessState, onResume: () -> Unit) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val until = remember(access.pausedUntilMs) { formatResumeTime(context, access.pausedUntilMs) }
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = NoticeShape,
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                ShapeBadge(MaterialShapes.Clover4Leaf, colors.tertiary) {
                    Icon(Icons.Rounded.HourglassTop, contentDescription = null, tint = colors.onTertiary)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.settings_last_fm_is_paused_until, until), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        if (access.longPause) {
                            stringResource(R.string.settings_it_kept_failing_after_the_last_pause)
                        } else {
                            stringResource(R.string.settings_5_requests_failed_within_an_hour_so)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            OutlinedButton(
                onClick = {
                    haptic.quickClick()
                    onResume()
                },
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onTertiaryContainer),
            ) { Text(stringResource(R.string.settings_try_last_fm_now)) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LastFmApiKeyCard(
    access: LastFmAccessState,
    onAddKey: () -> Unit,
    onUseBuiltIn: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxWidth(), shape = cardShapes.extraLarge, color = colors.surfaceContainer) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                MorphingShapeBadge(
                    from = MaterialShapes.Square,
                    to = MaterialShapes.Cookie12Sided,
                    morphed = access.usingOwnKey,
                    color = if (access.usingOwnKey) colors.primary else colors.secondaryContainer,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        Icons.Rounded.Key,
                        contentDescription = null,
                        tint = if (access.usingOwnKey) colors.onPrimary else colors.onSecondaryContainer,
                    )
                }
                AnimatedContent(
                    targetState = access.usingOwnKey to access.ownKeyHint,
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    modifier = Modifier.weight(1f),
                    label = "apiKeySource",
                ) { (own, hint) ->
                    Column {
                        Text(if (own) stringResource(R.string.settings_your_own_key) else stringResource(R.string.settings_inamis_shared_key), style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(
                            if (own) stringResource(R.string.settings_ends_in, hint.orEmpty()) else stringResource(R.string.settings_shared_by_everyone_using_inami),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            fontFamily = if (own) FontFamily.Monospace else null,
                        )
                    }
                }
            }
            if (access.recentFailures > 0 && !access.isPaused(System.currentTimeMillis())) {
                Text(
                    stringResource(R.string.settings_last_fm_failed_of_times_this_hour, access.recentFailures, access.failureLimit),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        onAddKey()
                    },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) { Text(if (access.usingOwnKey) stringResource(R.string.settings_change_key) else stringResource(R.string.settings_use_my_own_key)) }
                if (access.usingOwnKey) {
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            onUseBuiltIn()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(R.string.settings_use_inamis_key)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LastFmApiKeySheet(
    signedIn: Boolean,
    saveState: LastFmKeySaveState,
    onSave: (String, String) -> Unit,
    onEdited: () -> Unit,
    onCancelCheck: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var apiKey by rememberSaveable { mutableStateOf("") }
    var secret by rememberSaveable { mutableStateOf("") }
    var showSecret by rememberSaveable { mutableStateOf(false) }
    val checking = saveState == LastFmKeySaveState.Checking
    val rejected = saveState as? LastFmKeySaveState.Rejected
    val keyShapeError = apiKey.isNotEmpty() && !apiKey.trim().matches(KEY_PATTERN)
    val secretShapeError = secret.isNotEmpty() && !secret.trim().matches(KEY_PATTERN)
    val canSave = !checking && apiKey.isNotBlank() && secret.isNotBlank() && !keyShapeError && !secretShapeError

    LaunchedEffect(saveState) {
        when (saveState) {
            LastFmKeySaveState.Saved -> {
                haptic.successPulse()
                sheetState.hide()
                onDismiss()
            }
            is LastFmKeySaveState.Rejected -> haptic.elasticBounce()
            else -> Unit
        }
    }

    val submit = {
        if (canSave) {
            haptic.quickClick()
            onSave(apiKey, secret)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MorphingShapeBadge(
                from = MaterialShapes.Cookie12Sided,
                to = MaterialShapes.Sunny,
                morphed = checking,
                color = colors.primaryContainer,
                modifier = Modifier.size(64.dp),
                rotation = if (checking) 45f else 0f,
            ) { Icon(Icons.Rounded.Key, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(28.dp)) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.settings_bring_your_own_last_fm_key), style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(
                    stringResource(R.string.settings_a_free_key_from_last_fm_keeps),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            FilledTonalButton(
                onClick = {
                    haptic.quickClick()
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CREATE_KEY_URL))) }
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.settings_create_a_key_on_last_fm))
            }

            val keyError = rejected?.takeIf { it.field == LastFmKeyField.KEY }?.message
                ?: stringResource(R.string.settings_32_letters_and_numbers).takeIf { keyShapeError }
            OutlinedTextField(
                value = apiKey,
                onValueChange = {
                    apiKey = it.filterNot(Char::isWhitespace)
                    onEdited()
                },
                label = { Text(stringResource(R.string.settings_api_key)) },
                singleLine = true,
                enabled = !checking,
                isError = keyError != null,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                supportingText = { Text(keyError ?: stringResource(R.string.settings_shown_as_api_key_on_your_last)) },
                trailingIcon = {
                    when {
                        keyError != null -> Icon(Icons.Rounded.ErrorOutline, contentDescription = stringResource(R.string.settings_error))
                        apiKey.isNotEmpty() && !checking -> IconButton(onClick = { apiKey = ""; onEdited() }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.settings_clear_api_key))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )

            val secretError = rejected?.takeIf { it.field == LastFmKeyField.SECRET }?.message
                ?: stringResource(R.string.settings_32_letters_and_numbers).takeIf { secretShapeError }
            OutlinedTextField(
                value = secret,
                onValueChange = {
                    secret = it.filterNot(Char::isWhitespace)
                    onEdited()
                },
                label = { Text(stringResource(R.string.settings_shared_secret)) },
                singleLine = true,
                enabled = !checking,
                isError = secretError != null,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                supportingText = { Text(secretError ?: stringResource(R.string.settings_stays_encrypted_on_this_device)) },
                trailingIcon = {
                    if (secretError != null) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = stringResource(R.string.settings_error))
                    } else {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                if (showSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showSecret) stringResource(R.string.settings_hide_secret) else stringResource(R.string.settings_show_secret),
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )

            AnimatedVisibility(
                visible = rejected?.field == null && rejected != null,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                Text(
                    rejected?.message.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (signedIn) {
                Text(
                    stringResource(R.string.settings_saving_signs_you_out_since_a_last),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }

            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = submit,
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().height(height),
                shapes = buttonShapesFor(height),
            ) {
                AnimatedContent(
                    targetState = checking,
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    label = "saveKey",
                ) { busy ->
                    if (busy) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LoadingIndicator(Modifier.size(ButtonDefaults.iconSizeFor(height) + 8.dp), color = LocalContentColor.current)
                            Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                            Text(stringResource(R.string.settings_checking_with_last_fm), style = ButtonDefaults.textStyleFor(height))
                        }
                    } else {
                        Text(stringResource(R.string.settings_check_and_save), style = ButtonDefaults.textStyleFor(height))
                    }
                }
            }
            if (checking) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onCancelCheck()
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.shell_cancel)) }
            }
        }
    }
}

@Composable
private fun ShapeBadge(shape: RoundedPolygon, color: Color, content: @Composable () -> Unit) {
    Surface(shape = shape.toShape(), color = color, modifier = Modifier.size(48.dp)) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun rememberNowUntil(untilMs: Long): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(untilMs) {
        now = System.currentTimeMillis()
        val wait = untilMs - now
        if (wait > 0) {
            delay(wait + 500L)
            now = System.currentTimeMillis()
        }
    }
    return now
}

private fun formatResumeTime(context: android.content.Context, untilMs: Long): String {
    val time = DateFormat.getTimeFormat(context).format(Date(untilMs))
    return when {
        DateUtils.isToday(untilMs) -> time
        DateUtils.isToday(untilMs - DateUtils.DAY_IN_MILLIS) -> "tomorrow, $time"
        else -> DateUtils.formatDateTime(context, untilMs, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
    }
}

private fun LastFmKeyProblem.title(): String = when (this) {
    LastFmKeyProblem.MISSING -> "Last.fm needs an API key"
    LastFmKeyProblem.INVALID -> "Last.fm rejected the API key"
    LastFmKeyProblem.SUSPENDED -> "Last.fm suspended the API key"
    LastFmKeyProblem.BAD_SECRET -> "The shared secret doesn't match"
}

private fun LastFmKeyProblem.body(usingOwnKey: Boolean): String = when {
    this == LastFmKeyProblem.MISSING ->
        "This build has no key. Add your own free key to scrobble and see Last.fm stats; plays queue until then."
    this == LastFmKeyProblem.BAD_SECRET ->
        "Last.fm accepts the key but not its secret, so sign-in and scrobbling fail. Check the secret on your API account."
    usingOwnKey ->
        "Your key stopped working. Check it on your Last.fm API account or create a new one."
    else ->
        "Inami's shared key no longer works. Add your own free key to keep scrobbling and stats; plays queue until then."
}

private val NoticeShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(topStart = 32.dp, topEnd = 32.dp, bottomEnd = 32.dp, bottomStart = 8.dp)
private val KEY_PATTERN = Regex("[0-9a-fA-F]{32}")
private const val CREATE_KEY_URL = "https://www.last.fm/api/account/create"
