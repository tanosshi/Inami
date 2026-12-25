package com.tanos.inami.feature.shell.settings.backup

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.OnlineCopyLifetime
import com.tanos.inami.data.OnlineCopyProblem
import com.tanos.inami.data.OnlineCopyRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.groupRowShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.songinfo.StateHeader
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun OnlineCopySheet(
    step: OnlineCopyStep,
    password: TextFieldState,
    link: TextFieldState,
    onDismiss: () -> Unit,
    onChoose: (BackupExportSelection) -> Unit,
    onKeepFor: (OnlineCopyLifetime) -> Unit,
    onMakePassword: () -> Unit,
    onSend: () -> Unit,
    onReceive: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        when (step) {
            OnlineCopyStep.Loading, is OnlineCopyStep.Received ->
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            is OnlineCopyStep.Parts -> ExportBackupContent(
                catalog = step.catalog,
                onExport = onChoose,
                onDismiss = onDismiss,
                title = stringResource(R.string.settings_move_what_comes_along),
                subtitle = stringResource(R.string.settings_move_pick_what_the_other_phone_gets),
                action = stringResource(R.string.settings_move_next),
            )
            is OnlineCopyStep.Lock -> LockContent(step, password, onKeepFor, onMakePassword, onSend)
            is OnlineCopyStep.Sent -> SentContent(step, onDismiss)
            is OnlineCopyStep.Receive -> ReceiveContent(step, link, password, onReceive)
        }
    }
}

@Composable
private fun LockContent(
    step: OnlineCopyStep.Lock,
    password: TextFieldState,
    onKeepFor: (OnlineCopyLifetime) -> Unit,
    onMakePassword: () -> Unit,
    onSend: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var visible by rememberSaveable { mutableStateOf(false) }
    val longEnough = password.text.length >= OnlineCopyRepository.MIN_PASSWORD_LENGTH
    StepColumn(
        title = stringResource(R.string.settings_move_lock_it_with_a_password),
        text = stringResource(R.string.settings_move_locked_on_this_phone_first),
    ) {
        Column {
            PasswordField(
                state = password,
                visible = visible,
                onVisible = { visible = it },
                enabled = !step.busy,
                supporting = stringResource(R.string.settings_at_least_characters, OnlineCopyRepository.MIN_PASSWORD_LENGTH),
                error = null,
                onDone = onSend,
            )
            TextButton(
                onClick = {
                    haptic.microDialPrecision()
                    visible = true
                    onMakePassword()
                },
                enabled = !step.busy,
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(R.string.settings_move_make_one_for_me), Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_move_keep_it_online_for), style = MaterialTheme.typography.titleSmallEmphasized)
            val labels = OnlineCopyLifetime.entries.associateWith { stringResource(it.label) }
            val sending = stringResource(R.string.settings_move_sending)
            InamiConnectedChoiceGroup(
                options = OnlineCopyLifetime.entries,
                selected = step.lifetime,
                onSelect = onKeepFor,
                label = labels::getValue,
                disabledReason = { if (step.busy) sending else null },
            )
        }
        ProblemText(step.problem)
        BusyButton(stringResource(R.string.settings_move_send), stringResource(R.string.settings_move_sending), step.busy, longEnough, onSend)
    }
}

@Composable
private fun ReceiveContent(
    step: OnlineCopyStep.Receive,
    link: TextFieldState,
    password: TextFieldState,
    onReceive: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var visible by rememberSaveable { mutableStateOf(false) }
    val linkProblem = step.problem?.takeIf { it in LinkProblems }
    val passwordProblem = step.problem?.takeIf { it == OnlineCopyProblem.WRONG_PASSWORD }
    StepColumn(
        title = stringResource(R.string.settings_move_receive_your_data),
        text = stringResource(R.string.settings_move_paste_the_link_from_the_other_phone),
    ) {
        OutlinedTextField(
            state = link,
            label = { Text(stringResource(R.string.settings_move_link)) },
            enabled = !step.busy,
            isError = linkProblem != null,
            supportingText = linkProblem?.let { { Text(stringResource(it.text)) } },
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = cardShapes.large,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            trailingIcon = {
                val paste = stringResource(R.string.settings_move_paste)
                InamiTooltip(paste) {
                    IconButton(
                        onClick = {
                            haptic.quickClick()
                            scope.launch {
                                val clip = clipboard.getClipEntry()?.clipData
                                val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)
                                if (!text.isNullOrBlank()) link.setTextAndPlaceCursorAtEnd(text.trim().toString())
                            }
                        },
                        enabled = !step.busy,
                        shapes = IconButtonDefaults.shapes(),
                    ) { Icon(Icons.Rounded.ContentPaste, contentDescription = paste) }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        PasswordField(
            state = password,
            visible = visible,
            onVisible = { visible = it },
            enabled = !step.busy,
            supporting = null,
            error = passwordProblem?.let { stringResource(it.text) },
            onDone = onReceive,
        )
        ProblemText(step.problem.takeIf { linkProblem == null && passwordProblem == null })
        BusyButton(
            label = stringResource(R.string.settings_move_receive),
            busyLabel = stringResource(R.string.settings_move_receiving),
            busy = step.busy,
            enabled = link.text.isNotBlank() && password.text.isNotEmpty(),
            onClick = onReceive,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SentContent(step: OnlineCopyStep.Sent, onDone: () -> Unit) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    LaunchedEffect(step) { haptic.successPulse() }
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        StateHeader(
            icon = Icons.Rounded.CloudDone,
            title = stringResource(R.string.settings_move_its_online),
            detail = stringResource(R.string.settings_move_deletes_itself, expiryText(step.copy.expiresAtMs)),
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            CopyRow(stringResource(R.string.settings_move_link), step.copy.link, first = true, secret = false)
            CopyRow(stringResource(R.string.settings_move_password), step.password, first = false, secret = true)
        }
        Text(
            stringResource(R.string.settings_move_send_the_password_another_way),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = {
                    haptic.quickClick()
                    context.shareLink(step.copy.link)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = height),
                shapes = buttonShapesFor(height),
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                Text(
                    stringResource(R.string.settings_move_share_link),
                    Modifier.padding(start = ButtonDefaults.iconSpacingFor(height)),
                    style = ButtonDefaults.textStyleFor(height),
                )
            }
            TextButton(
                onClick = {
                    haptic.quickClick()
                    onDone()
                },
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.shell_done)) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CopyRow(label: String, value: String, first: Boolean, secret: Boolean) {
    val haptic = LocalHapticController.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copies by remember { mutableStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copies) {
        if (copies == 0) return@LaunchedEffect
        copied = true
        delay(COPIED_SHOWN_MS)
        copied = false
    }
    Surface(
        shape = groupRowShape(first = first, last = !first),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleMediumEmphasized)
            }
            val action = stringResource(if (copied) R.string.settings_move_copied else R.string.shell_copy)
            InamiTooltip(action) {
                IconButton(
                    onClick = {
                        haptic.quickClick()
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(clipOf(label, value, secret)))
                            copies++
                        }
                    },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Icon(if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy, contentDescription = "$action: $label")
                }
            }
        }
    }
}

@Composable
private fun StepColumn(title: String, text: String, content: @Composable () -> Unit) {
    RevealColumn(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        spacing = 20.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PasswordField(
    state: TextFieldState,
    visible: Boolean,
    onVisible: (Boolean) -> Unit,
    enabled: Boolean,
    supporting: String?,
    error: String?,
    onDone: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val below = error ?: supporting
    OutlinedSecureTextField(
        state = state,
        label = { Text(stringResource(R.string.settings_move_password)) },
        enabled = enabled,
        isError = error != null,
        supportingText = below?.let { { Text(it) } },
        shape = cardShapes.large,
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        onKeyboardAction = { onDone() },
        trailingIcon = {
            val label = stringResource(if (visible) R.string.settings_move_hide_password else R.string.settings_move_show_password)
            InamiTooltip(label) {
                IconButton(
                    onClick = {
                        haptic.quickClick()
                        onVisible(!visible)
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) { Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = label) }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BusyButton(label: String, busyLabel: String, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = {
            haptic.quickClick()
            onClick()
        },
        enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = height),
        shapes = buttonShapesFor(height),
    ) {
        if (busy) {
            LoadingIndicator(Modifier.size(ButtonDefaults.iconSizeFor(height)))
            Text(
                busyLabel,
                Modifier.padding(start = ButtonDefaults.iconSpacingFor(height)).semantics { liveRegion = LiveRegionMode.Polite },
                style = ButtonDefaults.textStyleFor(height),
            )
        } else {
            Text(label, style = ButtonDefaults.textStyleFor(height))
        }
    }
}

@Composable
private fun ProblemText(problem: OnlineCopyProblem?) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val shown = rememberLastShown(problem)
    LaunchedEffect(problem) { if (problem != null) haptic.elasticBounce() }
    AnimatedVisibility(
        visible = problem != null,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        if (shown != null) {
            Text(
                stringResource(shown.text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private val LinkProblems = setOf(OnlineCopyProblem.NOT_A_LINK, OnlineCopyProblem.GONE, OnlineCopyProblem.NOT_A_COPY)

private val OnlineCopyProblem.text: Int
    @StringRes get() = when (this) {
        OnlineCopyProblem.OFFLINE_MODE -> R.string.settings_move_problem_offline_mode
        OnlineCopyProblem.NO_INTERNET -> R.string.settings_move_problem_no_internet
        OnlineCopyProblem.SERVICES_DOWN -> R.string.settings_move_problem_services_down
        OnlineCopyProblem.TOO_BIG -> R.string.settings_move_problem_too_big
        OnlineCopyProblem.NOT_A_LINK -> R.string.settings_move_problem_not_a_link
        OnlineCopyProblem.GONE -> R.string.settings_move_problem_gone
        OnlineCopyProblem.NOT_A_COPY -> R.string.settings_move_problem_not_a_copy
        OnlineCopyProblem.WRONG_PASSWORD -> R.string.settings_move_problem_wrong_password
        OnlineCopyProblem.FAILED -> R.string.settings_move_problem_failed
    }

private val OnlineCopyLifetime.label: Int
    @StringRes get() = when (this) {
        OnlineCopyLifetime.HOUR -> R.string.settings_move_1_hour
        OnlineCopyLifetime.HALF_DAY -> R.string.settings_move_12_hours
        OnlineCopyLifetime.DAY -> R.string.settings_move_1_day
        OnlineCopyLifetime.THREE_DAYS -> R.string.settings_move_3_days
    }

@Composable
internal fun expiryText(atMs: Long): String {
    val context = LocalContext.current
    return remember(atMs, context) {
        DateUtils.formatDateTime(
            context, atMs,
            DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or
                DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_ABBREV_ALL,
        )
    }
}

private fun Context.shareLink(link: String) {
    val message = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, getString(R.string.settings_move_share_message, link))
    startActivity(Intent.createChooser(message, null))
}

private fun clipOf(label: String, value: String, secret: Boolean): ClipData = ClipData.newPlainText(label, value).apply {
    // Keeps the password out of the preview Android shows after copying.
    if (secret && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
}

private const val COPIED_SHOWN_MS = 2_000L
