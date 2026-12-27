package com.tanos.inami.feature.shell.news

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.update.UpdateInstall
import com.tanos.inami.data.update.isBusy
import com.tanos.inami.data.update.of
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.health.SheetButtons
import com.tanos.inami.feature.shell.settings.openSafely
import com.tanos.inami.model.ReleaseHighlight
import com.tanos.inami.model.ReleaseNotes
import com.tanos.inami.model.ReleaseSection
import com.tanos.inami.provider.ui.LocalProviders
import kotlinx.coroutines.launch

/** Opens "What's new" or "New version" by itself, at most one per opening and only while [quiet]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewsSheetHost(
    quiet: Boolean,
    onOpenPlace: (NewsPlace) -> Unit,
    onSetUp: (HardwareQuestion) -> Unit,
    viewModel: NewsSheetViewModel = hiltViewModel(),
) {
    val sheet by viewModel.sheet.collectAsStateWithLifecycle()
    val install by viewModel.install.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // Here and not in the sheet: the download goes on when the sheet is closed, and About starts it too.
    LaunchedEffect(viewModel, lifecycleOwner, context) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.confirmations.collect { question -> runCatching { context.startActivity(question) } }
        }
    }
    val haptic = LocalHapticController.current
    val uriHandler = LocalUriHandler.current
    val currentQuiet by rememberUpdatedState(quiet)
    LaunchedEffect(quiet) { viewModel.setQuiet(quiet) }
    var leftAt by rememberSaveable { mutableLongStateOf(0L) }
    LifecycleStartEffect(viewModel) {
        // Coming back after a while counts as opening Inami again; turning the phone doesn't.
        if (System.currentTimeMillis() - leftAt > NEW_OPENING_AFTER_MS) viewModel.onOpened()
        viewModel.setQuiet(currentQuiet)
        onStopOrDispose {
            leftAt = System.currentTimeMillis()
            viewModel.setQuiet(false)
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var shown by remember { mutableStateOf(sheet) }
    LaunchedEffect(sheet) {
        if (sheet == null) sheetState.hide()
        shown = sheet
    }
    when (val content = sheet ?: shown) {
        is NewsSheet.WhatsNew -> WhatsNewSheet(
            notes = content.notes,
            sheetState = sheetState,
            onOpenPlace = { viewModel.close(); onOpenPlace(it) },
            onDismiss = viewModel::close,
        )
        is NewsSheet.NewVersion -> ModalBottomSheet(onDismissRequest = viewModel::close, sheetState = sheetState) {
            NewVersionContent(
                update = content.update,
                install = install.of(content.update.version),
                onGet = {
                    haptic.quickClick()
                    if (!viewModel.install(content.update)) {
                        uriHandler.openSafely(content.update.releaseUrl)
                        viewModel.close()
                    }
                },
                onCancel = { haptic.quickClick(); viewModel.cancelInstall() },
                onOpenRelease = { haptic.quickClick(); uriHandler.openSafely(content.update.releaseUrl) },
                onLater = { haptic.quickClick(); viewModel.close() },
                onSkip = { haptic.quickClick(); viewModel.skip(content.update) },
            )
        }
        is NewsSheet.Hardware -> ModalBottomSheet(onDismissRequest = viewModel::close, sheetState = sheetState) {
            HardwareSheetContent(
                question = content.question,
                onConfirm = { haptic.quickClick(); viewModel.close(); onSetUp(content.question) },
                onDecline = { haptic.quickClick(); viewModel.close() },
            )
        }
        null -> Unit
    }
}

/** The notes of one or more versions, newest first. Also opened from About with every version. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WhatsNewSheet(
    notes: List<ReleaseNotes>,
    onOpenPlace: (NewsPlace) -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        NewsLayout(
            title = stringResource(R.string.shell_whats_new),
            version = notes.first().version,
            list = {
                notes.forEachIndexed { index, version ->
                    if (index > 0) item(key = "version:${version.version}") { OlderVersion(version.version) }
                    releaseNotes(version, onOpenPlace)
                }
            },
        ) {
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = {
                    haptic.quickClick()
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                },
                shapes = buttonShapesFor(height),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
                modifier = Modifier.fillMaxWidth().heightIn(min = height),
            ) { Text(stringResource(R.string.news_got_it), style = ButtonDefaults.textStyleFor(height)) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NewVersionContent(
    update: AppUpdateCheck.Available,
    install: UpdateInstall,
    onGet: () -> Unit,
    onCancel: () -> Unit,
    onOpenRelease: () -> Unit,
    onLater: () -> Unit,
    onSkip: () -> Unit,
) {
    val context = LocalContext.current
    val details = remember(update) {
        listOfNotNull(
            "You have ${InamiConstants.APP_VERSION}",
            update.file?.sizeBytes?.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(context, it) },
        ).joinToString(" · ")
    }
    NewsLayout(
        title = stringResource(R.string.news_new_version),
        version = update.version,
        details = details,
        important = update.notes?.important,
        list = { update.notes?.let { releaseNotes(it, onOpenPlace = null) } },
    ) {
        UpdateInstallStatus(install, Modifier.padding(bottom = 12.dp))
        if (install.isBusy) {
            val height = ButtonDefaults.MediumContainerHeight
            FilledTonalButton(
                onClick = onCancel,
                shapes = buttonShapesFor(height),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
                modifier = Modifier.fillMaxWidth().heightIn(min = height),
            ) { Text(stringResource(R.string.shell_cancel), style = ButtonDefaults.textStyleFor(height)) }
            return@NewsLayout
        }
        SheetButtons(
            confirm = when {
                update.file == null -> stringResource(R.string.news_open_on_github)
                install is UpdateInstall.Ready -> stringResource(R.string.news_install)
                install is UpdateInstall.Failed -> stringResource(R.string.shell_try_again)
                else -> stringResource(R.string.shell_get, update.version)
            },
            decline = stringResource(R.string.news_later),
            enabled = true,
            busy = false,
            onConfirm = onGet,
            onDecline = onLater,
        )
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (install is UpdateInstall.Failed) {
                TextButton(onClick = onOpenRelease, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.news_open_on_github)) }
            } else if (update.notes == null && update.file != null) {
                TextButton(onClick = onOpenRelease, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.news_see_what_changed)) }
            }
            TextButton(onClick = onSkip, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.news_skip_this_version)) }
        }
    }
}

/** Title and version stay at the top and the buttons at the bottom; only the notes scroll. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NewsLayout(
    title: String,
    version: String,
    details: String? = null,
    important: String? = null,
    list: LazyListScope.() -> Unit,
    buttons: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Column(
                Modifier.clearAndSetSemantics {
                    heading()
                    contentDescription = "$title: Inami $version"
                },
            ) {
                Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
                Text(
                    version,
                    style = MaterialTheme.typography.displaySmallEmphasized.tabularFigures(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (details != null) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodyMedium.tabularFigures(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (important != null) {
                Text(important, style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.padding(top = 12.dp))
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            content = list,
        )
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { buttons() }
    }
}

private fun LazyListScope.releaseNotes(notes: ReleaseNotes, onOpenPlace: ((NewsPlace) -> Unit)?) {
    val version = notes.version
    itemsIndexed(notes.highlights, key = { index, _ -> "$version:highlight:$index" }) { index, highlight ->
        HighlightRow(highlight, index, notes.highlights.size, onOpenPlace)
    }
    itemsIndexed(notes.sections, key = { _, section -> "$version:${section.kind}" }) { index, section ->
        SectionRow(section, index, notes.sections.size, Modifier.padding(top = if (index == 0 && notes.highlights.isNotEmpty()) 12.dp else 0.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HighlightRow(highlight: ReleaseHighlight, index: Int, count: Int, onOpenPlace: ((NewsPlace) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val providers = LocalProviders.current
    val place = remember(highlight, providers) { onOpenPlace?.let { highlight.place(providers) } }
    var morphed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { morphed = true }
    SegmentedListItem(
        index = index,
        count = count,
        containerColor = colors.surfaceContainerHigh,
        onClick = place?.let { { haptic.quickClick(); onOpenPlace?.invoke(it) } },
        onClickLabel = stringResource(R.string.news_show_me),
    ) {
        MorphingShapeBadge(
            from = MaterialShapes.Circle,
            to = if (index % 2 == 0) MaterialShapes.SoftBurst else MaterialShapes.Cookie9Sided,
            morphed = morphed,
            color = colors.tertiaryContainer,
            modifier = Modifier.size(48.dp),
        ) { Icon(highlight.image, contentDescription = null, tint = colors.onTertiaryContainer, modifier = Modifier.size(24.dp)) }
        Column(Modifier.weight(1f)) {
            Text(highlight.title, style = MaterialTheme.typography.titleMediumEmphasized)
            if (highlight.text.isNotEmpty()) {
                Text(highlight.text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            }
        }
        if (place != null) {
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SectionRow(section: ReleaseSection, index: Int, count: Int, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, motion.fastSpatial(), label = "newsSectionArrow")
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier.semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        onClick = { haptic.quickClick(); open = !open },
        onClickLabel = if (open) stringResource(R.string.news_hide) else stringResource(R.string.news_show),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "${section.kind.title} · ${section.lines.size}",
                style = MaterialTheme.typography.titleSmallEmphasized.tabularFigures(),
            )
            AnimatedVisibility(
                visible = open,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    section.lines.forEach { line -> Text(line, style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        Icon(
            Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.rotate(turn),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OlderVersion(version: String) {
    Text(
        version,
        style = MaterialTheme.typography.titleLargeEmphasized.tabularFigures(),
        modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp).semantics {
            heading()
            contentDescription = "Inami $version"
        },
    )
}

private const val NEW_OPENING_AFTER_MS = 30 * 60 * 1_000L
