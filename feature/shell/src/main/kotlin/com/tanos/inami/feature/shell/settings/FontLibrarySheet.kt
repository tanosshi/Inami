package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.component.InamiTooltip
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.appFontFamily
import com.tanos.inami.designsystem.customFontFamily
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.CustomFont
import kotlinx.coroutines.delay

private val FontRowOuter = 28.dp
private val FontRowInner = 6.dp

private val FontMimeTypes = arrayOf(
    "font/*",
    "application/x-font-ttf",
    "application/x-font-otf",
    "application/vnd.ms-opentype",
    "application/zip",
    "application/x-zip-compressed",
    "application/octet-stream",
)

/** Built-in typefaces plus everything the user imports or picks from the phone. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppFontSheet(
    selected: AppFont,
    allowAutomatic: Boolean,
    onSelectBuiltIn: (AppFont) -> Unit,
    onDismiss: () -> Unit,
    viewModel: FontLibraryViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val imported by viewModel.importedFonts.collectAsStateWithLifecycle()
    val applied by viewModel.appliedFont.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    var showLinkDialog by rememberSaveable { mutableStateOf(false) }
    var showSystemFonts by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.importFiles(uris)
    }
    val builtIns = remember(allowAutomatic) {
        AppFont.entries.filterNot { it == AppFont.DEFAULT_SANS || it == AppFont.CUSTOM || !allowAutomatic && it == AppFont.AUTO }
    }
    val working = importState is FontImportState.Working

    LaunchedEffect(importState) {
        when (importState) {
            is FontImportState.Applied -> {
                haptic.successPulse()
                delay(2_500)
                viewModel.dismissMessage()
            }
            is FontImportState.Failed -> haptic.quickClick()
            else -> Unit
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            item(key = "header") {
                Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
                    Text("Font", style = MaterialTheme.typography.headlineSmallEmphasized)
                    Text(
                        "Pick a built-in typeface, or bring your own. Fonts you add stay on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            item(key = "actions") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                ) {
                    FontSourceButton(Icons.Rounded.FileOpen, "Import font", enabled = !working) {
                        picker.launch(FontMimeTypes)
                    }
                    FontSourceButton(Icons.Rounded.Link, "From a link", enabled = !working) { showLinkDialog = true }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        FontSourceButton(Icons.Rounded.PhoneAndroid, "From this phone", enabled = !working) {
                            viewModel.loadSystemFonts()
                            showSystemFonts = true
                        }
                    }
                }
            }
            item(key = "status") {
                AnimatedVisibility(
                    visible = importState !is FontImportState.Idle && importState !is FontImportState.Choose,
                    enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                    exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                ) {
                    ImportStatus(importState, onDismiss = viewModel::dismissMessage)
                }
            }
            sectionTitle("Built in")
            itemsIndexed(builtIns, key = { _, font -> "builtin:${font.name}" }) { index, font ->
                FontRow(
                    name = appFontLabel(font),
                    family = appFontFamily(font),
                    selected = font == selected,
                    top = if (index == 0) FontRowOuter else FontRowInner,
                    bottom = if (index == builtIns.lastIndex) FontRowOuter else FontRowInner,
                    onClick = {
                        haptic.quickClick()
                        onSelectBuiltIn(font)
                    },
                )
            }
            sectionTitle("Your fonts")
            if (imported.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "Fonts you import show up here. TTF and OTF files work, alone or inside a ZIP.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            } else {
                itemsIndexed(imported, key = { _, font -> "imported:${font.id}" }) { index, font ->
                    val family = remember(font) { customFontFamily(font) }
                    FontRow(
                        name = font.name,
                        family = family,
                        selected = selected == AppFont.CUSTOM && applied?.id == font.id,
                        top = if (index == 0) FontRowOuter else FontRowInner,
                        bottom = if (index == imported.lastIndex) FontRowOuter else FontRowInner,
                        supporting = faceSummary(font),
                        onClick = {
                            haptic.quickClick()
                            viewModel.apply(font)
                        },
                        trailing = {
                            InamiTooltip("Remove ${font.name}") {
                                IconButton(
                                    onClick = { haptic.quickClick(); viewModel.delete(font) },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove ${font.name}")
                                }
                            }
                        },
                    )
                }
            }
            applied?.takeIf { it.system && selected == AppFont.CUSTOM }?.let { systemFont ->
                sectionTitle("From this phone")
                item(key = "system-applied") {
                    FontRow(
                        name = systemFont.name,
                        family = remember(systemFont) { customFontFamily(systemFont) },
                        selected = true,
                        top = FontRowOuter,
                        bottom = FontRowOuter,
                        supporting = faceSummary(systemFont),
                        onClick = { haptic.quickClick() },
                    )
                }
            }
        }
    }

    if (showLinkDialog) {
        FontLinkDialog(
            onDismiss = { showLinkDialog = false },
            onImport = { link ->
                showLinkDialog = false
                viewModel.importLink(link)
            },
        )
    }
    (importState as? FontImportState.Choose)?.let { choice ->
        FontChoiceDialog(
            title = "Pick a font",
            body = "That import holds ${choice.candidates.size} families. Pick the one to use.",
            fonts = choice.candidates,
            onPick = viewModel::choose,
            onDismiss = viewModel::cancelChoice,
        )
    }
    if (showSystemFonts) {
        SystemFontsSheet(
            viewModel = viewModel,
            onPick = { font ->
                showSystemFonts = false
                viewModel.apply(font)
            },
            onDismiss = { showSystemFonts = false },
        )
    }
}

private fun LazyListScope.sectionTitle(title: String) {
    item(key = "title:$title") {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp),
        )
    }
}

private fun faceSummary(font: CustomFont): String {
    val variable = font.faces.any { it.variable }
    val count = font.faces.size
    return when {
        variable -> "Variable font"
        count == 1 -> "1 style"
        else -> "$count styles"
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FontSourceButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    FilledTonalButton(
        onClick = { haptic.quickClick(); onClick() },
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Text(label, modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportStatus(state: FontImportState, onDismiss: () -> Unit) {
    val motion = InamiMotion.current
    val error = state is FontImportState.Failed
    Surface(
        shape = RoundedCornerShape(FontRowOuter),
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "fontImportStatus",
        ) { current ->
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (current) {
                    is FontImportState.Working -> {
                        LoadingIndicator(Modifier.size(28.dp))
                        Text(current.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                    is FontImportState.Applied -> {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Text("Now using ${current.name}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                    is FontImportState.Failed -> {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null)
                        Text(current.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        InamiTooltip("Dismiss") {
                            IconButton(onClick = onDismiss, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun FontRow(
    name: String,
    family: FontFamily?,
    selected: Boolean,
    top: Dp,
    bottom: Dp,
    onClick: () -> Unit,
    supporting: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp).heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Aa",
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = family),
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = family),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when {
                    family == null -> Text(
                        "The font file is missing",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    supporting != null -> Text(
                        supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected")
            }
            trailing?.invoke()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FontLinkDialog(onDismiss: () -> Unit, onImport: (String) -> Unit) {
    var link by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Link, contentDescription = null) },
        title = { Text("Import from a link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Paste a Google Fonts page, or a direct link to a TTF, OTF or ZIP file.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it },
                    placeholder = { Text("fonts.google.com/specimen/…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (link.isNotBlank()) onImport(link) }),
                    supportingText = {
                        Text("Downloaded once from that site (for Google Fonts: fonts.google.com, which sees your IP address), then kept on this phone.")
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onImport(link) }, enabled = link.isNotBlank(), shapes = ButtonDefaults.shapes()) {
                Text("Import")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FontChoiceDialog(
    title: String,
    body: String,
    fonts: List<CustomFont>,
    onPick: (CustomFont) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(body, style = MaterialTheme.typography.bodyMedium)
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.heightIn(max = 360.dp),
                ) {
                    itemsIndexed(fonts, key = { _, font -> font.id }) { index, font ->
                        FontRow(
                            name = font.name,
                            family = remember(font) { customFontFamily(font) },
                            selected = false,
                            top = if (index == 0) FontRowOuter else FontRowInner,
                            bottom = if (index == fonts.lastIndex) FontRowOuter else FontRowInner,
                            supporting = faceSummary(font),
                            onClick = { haptic.quickClick(); onPick(font) },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SystemFontsSheet(
    viewModel: FontLibraryViewModel,
    onPick: (CustomFont) -> Unit,
    onDismiss: () -> Unit,
) {
    val state by viewModel.systemFonts.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Text("Fonts on this phone", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                "Inami uses the font straight from the system, so nothing is copied.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
        }
        when (val current = state) {
            SystemFontsState.Loading -> Box(Modifier.fillMaxWidth().heightIn(min = 240.dp), contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.size(56.dp))
            }
            is SystemFontsState.Loaded -> if (current.fonts.isEmpty()) {
                Text(
                    "No usable fonts were found on this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(current.fonts, key = { _, font -> font.id }) { index, font ->
                        FontRow(
                            name = font.name,
                            family = remember(font) { customFontFamily(font) },
                            selected = false,
                            top = if (index == 0) FontRowOuter else FontRowInner,
                            bottom = if (index == current.fonts.lastIndex) FontRowOuter else FontRowInner,
                            supporting = faceSummary(font),
                            onClick = { haptic.quickClick(); onPick(font) },
                        )
                    }
                }
            }
        }
    }
}
