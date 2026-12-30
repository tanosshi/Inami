package com.tanos.inami.feature.shell.settings

import android.content.Intent
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.common.diagnostics.CrashKind
import com.tanos.inami.common.diagnostics.CrashReport
import com.tanos.inami.common.timeAgo
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.help.withoutPrivateBits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CrashReportsCard(
    reports: List<CrashReport>,
    onDelete: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticController.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val hasReports = reports.isNotEmpty()
    val chevronTurn by animateFloatAsState(
        targetValue = if (expanded && hasReports) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "crashChevron",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = hasReports) {
                        expanded = !expanded
                        if (expanded) haptics.accordionUnfold() else haptics.sectionClose()
                    }
                    .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                KindBadge(
                    icon = if (hasReports) Icons.Rounded.BugReport else Icons.Rounded.CheckCircle,
                    alert = hasReports,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_crash_reports), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (hasReports) {
                            stringResource(R.string.settings_recorded_latest, reports.size, relativeTime(reports.first().timeMillis))
                        } else {
                            stringResource(R.string.settings_no_crashes_or_freezes_recorded)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (hasReports) {
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) stringResource(R.string.settings_hide_crash_reports) else stringResource(R.string.settings_show_crash_reports),
                        modifier = Modifier.padding(end = 8.dp).rotate(chevronTurn),
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded && hasReports,
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(InamiMotion.current.effects()),
                exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(InamiMotion.current.effects()),
            ) {
                Column(modifier = Modifier.padding(bottom = 6.dp)) {
                    Column(modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                        reports.forEach { report ->
                            CrashReportRow(report) {
                                haptics.sectionOpen()
                                openId = report.id
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            haptics.quickClick()
                            onClearAll()
                            expanded = false
                        },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.align(Alignment.End).padding(end = 8.dp),
                    ) {
                        Text(stringResource(R.string.settings_clear_all))
                    }
                }
            }
        }
    }

    val open = reports.firstOrNull { it.id == openId }
    if (open != null) {
        CrashReportSheet(
            report = open,
            onDismiss = { openId = null },
            onDelete = {
                openId = null
                onDelete(open.id)
            },
        )
    }
}

@Composable
private fun CrashReportRow(report: CrashReport, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KindBadge(icon = report.kind.icon, alert = true)
        Column(modifier = Modifier.weight(1f)) {
            Text(report.kind.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            Text(
                report.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            relativeTime(report.timeMillis).replaceFirstChar(Char::uppercase),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CrashReportSheet(report: CrashReport, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val shareable = remember(report) { report.text.withoutPrivateBits() }
    val context = LocalContext.current
    val haptics = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(shareable.toByteArray()) } != null
                }.getOrDefault(false)
            }
            if (saved) haptics.successPulse()
            Toast.makeText(context, if (saved) "Report saved" else "Couldn't save the report", Toast.LENGTH_SHORT).show()
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KindBadge(icon = report.kind.icon, alert = true)
                Column(modifier = Modifier.weight(1f)) {
                    Text(report.kind.label, style = MaterialTheme.typography.headlineSmallEmphasized)
                    Text(
                        DateUtils.formatDateTime(
                            context,
                            report.timeMillis,
                            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                InamiTooltip(stringResource(R.string.settings_delete_report)) {
                    IconButton(
                        onClick = {
                            haptics.quickClick()
                            scope.launch { sheetState.hide() }.invokeOnCompletion { onDelete() }
                        },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.settings_delete_report), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        haptics.quickClick()
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_SUBJECT, "Inami ${report.kind.label.lowercase()} report")
                            .putExtra(Intent.EXTRA_TEXT, shareable)
                        context.startActivity(Intent.createChooser(send, "Share report"))
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.shell_share), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
                OutlinedButton(
                    onClick = {
                        haptics.quickClick()
                        saver.launch(report.id)
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.settings_save), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
            Surface(shape = cardShapes.large, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                SelectionContainer {
                    Text(
                        text = report.text,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun KindBadge(icon: ImageVector, alert: Boolean) {
    val container = if (alert) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val content = if (alert) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Box(
        modifier = Modifier.size(36.dp).background(container, badgeShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
    }
}

private val CrashKind.icon: ImageVector
    get() = when (this) {
        CrashKind.CRASH -> Icons.Rounded.BugReport
        CrashKind.FREEZE -> Icons.Rounded.HourglassBottom
        CrashKind.NATIVE_CRASH -> Icons.Rounded.Memory
        CrashKind.STOPPED_BY_SYSTEM -> Icons.Rounded.PowerSettingsNew
    }

@Composable
private fun relativeTime(millis: Long): String = remember(millis) {
    timeAgo(millis)
}
