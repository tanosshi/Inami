package com.tanos.inami.feature.shell.health

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.PromptMoment
import com.tanos.inami.data.downloadFolderPickerStart
import com.tanos.inami.data.health.SourceChoice
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.health.displayName
import com.tanos.inami.designsystem.health.line
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AppPermission
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FolderState
import com.tanos.inami.model.Need
import com.tanos.inami.model.SourceKind

/** Hosted once above the whole app: any switch or button that lacks something opens this sheet through [LocalFeatureHealth]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeatureSheetHost(viewModel: FeatureSheetViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val health = LocalFeatureHealth.current
    val context = LocalContext.current
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.onFolderPicked(it.toString()) }
    }
    LaunchedEffect(viewModel) { viewModel.finished.collect { haptic.successPulse() } }
    LifecycleResumeEffect(health) {
        health.refreshPermissions()
        onPauseOrDispose { }
    }

    // The last content stays while the sheet slides out.
    var shown by remember { mutableStateOf(state) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(state) {
        if (state == null) sheetState.hide()
        shown = state
    }
    val content = state ?: shown ?: return
    ModalBottomSheet(onDismissRequest = viewModel::dismiss, sheetState = sheetState) {
        FeatureSheetContent(
            state = content,
            online = online,
            onToggleSource = { haptic.toggleSwitch(); viewModel.toggleSource(it) },
            onRetry = { haptic.quickClick(); viewModel.loadChoices() },
            onConfirm = {
                haptic.quickClick()
                when (val need = content.need) {
                    is Need.DownloadFolder -> folderPicker.launch(downloadFolderPickerStart(content.savedFolder))
                    is Need.Source -> viewModel.confirmSources()
                    is Need.Feature -> viewModel.turnOnFeature()
                    is Need.SignIn, Need.LastFmPro -> viewModel.leaveFor()
                    is Need.Permission -> {
                        viewModel.leaveFor()
                        runCatching { context.startActivity(need.permission.settingsIntent(context.packageName)) }
                    }
                }
            },
            onDecline = { haptic.quickClick(); viewModel.dismiss() },
            onStopSavingLikes = { haptic.quickClick(); viewModel.stopSavingLikes() },
            onUseYouTube = { haptic.quickClick(); viewModel.useYouTubeForDownloads() },
        )
    }
}

private fun AppPermission.settingsIntent(packageName: String): Intent = when (this) {
    AppPermission.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
    AppPermission.NOTIFICATIONS ->
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
}

@Composable
internal fun FeatureSheetContent(
    state: FeatureSheetState,
    online: Boolean,
    onToggleSource: (String) -> Unit,
    onRetry: () -> Unit,
    onConfirm: () -> Unit,
    onDecline: () -> Unit,
    onStopSavingLikes: () -> Unit,
    onUseYouTube: () -> Unit,
) {
    val texts = remember(state.id, state.need, state.moment) { state.texts() }
    RevealColumn(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        spacing = 20.dp,
    ) {
        SheetHeader(icon = state.need.icon, title = texts.title, body = texts.body)
        val need = state.need
        if (need is Need.Source) {
            SourceList(
                choices = state.choices,
                picked = state.picked,
                busy = state.busy,
                onToggle = onToggleSource,
                modifier = Modifier.weight(1f, fill = false),
            )
            SourceFootnote(picked = state.pickedChoices, online = online)
        }
        SheetError(state.error)
        val loadFailed = need is Need.Source && state.choices?.isEmpty() == true
        SheetButtons(
            confirm = when {
                loadFailed -> stringResource(R.string.shell_try_again)
                need is Need.Source && !online && state.pickedChoices.any { it.needsInternet } -> stringResource(R.string.shell_turn_on_later)
                else -> texts.confirm
            },
            decline = stringResource(R.string.shell_not_now),
            enabled = need !is Need.Source || loadFailed || state.picked.isNotEmpty(),
            busy = state.busy,
            onConfirm = if (loadFailed) onRetry else onConfirm,
            onDecline = onDecline,
        )
        if (state.canUseYouTube) {
            TextButton(
                onClick = onUseYouTube,
                enabled = !state.busy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) { Text(stringResource(R.string.health_download_from_youtube_instead)) }
        }
        if (state.id == FeatureId.LIKE_DOWNLOADS && state.moment == PromptMoment.USE) {
            TextButton(
                onClick = onStopSavingLikes,
                enabled = !state.busy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) { Text(stringResource(R.string.health_dont_download_likes)) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SheetHeader(icon: ImageVector, title: String, body: String) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(64.dp).background(colors.tertiaryContainer, MaterialShapes.SoftBurst.toShape()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.onTertiaryContainer, modifier = Modifier.size(28.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
    }
    Text(
        text = body,
        style = MaterialTheme.typography.bodyLarge,
        color = colors.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().animateContentSize(InamiMotion.current.spatial()),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SourceList(
    /** Null while they load. */
    choices: List<SourceChoice>?,
    picked: Set<String>,
    busy: Boolean,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (choices == null) {
        Box(modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
            LoadingIndicator(Modifier.size(48.dp))
        }
        return
    }
    LazyColumn(modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        itemsIndexed(choices, key = { _, choice -> choice.id }) { index, choice ->
            val checked = choice.id in picked
            SegmentedListItem(
                checked = checked,
                onCheckedChange = { onToggle(choice.id) },
                enabled = !busy,
                shapes = ListItemDefaults.segmentedShapes(index = index, count = choices.size),
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                leadingContent = { Checkbox(checked = checked, onCheckedChange = null, enabled = !busy) },
                supportingContent = choice.description.takeIf(String::isNotBlank)?.let { note ->
                    { Text(note, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                },
            ) { Text(choice.name) }
        }
    }
}

/** Says before the tap who will be contacted, as the install dialog of a plugin does. */
@Composable
internal fun SourceFootnote(picked: List<SourceChoice>, online: Boolean) {
    val visible = picked.any { it.hosts.isNotEmpty() }
    val shown = rememberLastShown(picked.takeIf { visible }).orEmpty()
    val hosts = remember(shown) { shown.flatMap { it.hosts }.distinct() }
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial()),
    ) {
        Text(
            text = buildString {
                append(stringResource(R.string.health_inami_will_contact)).append(hosts.joinToString()).append('.')
                if (shown.any { it.contactsYouTube }) {
                    append(stringResource(R.string.health_youre_responsible_for_following_youtubes))
                }
                if (!online && shown.any { it.needsInternet }) {
                    append(stringResource(R.string.health_youre_offline_inami_can_finish_this_when))
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SheetError(message: String?) {
    val motion = InamiMotion.current
    var last by remember { mutableStateOf(message.orEmpty()) }
    if (message != null) last = message
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial()),
    ) {
        Row(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Text(last, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SheetButtons(
    confirm: String,
    decline: String,
    enabled: Boolean,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDecline: () -> Unit,
) {
    val height = ButtonDefaults.MediumContainerHeight
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        FilledTonalButton(
            onClick = onDecline,
            shapes = buttonShapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
            modifier = Modifier.heightIn(min = height),
        ) { Text(decline, style = ButtonDefaults.textStyleFor(height)) }
        Button(
            onClick = { if (!busy) onConfirm() },
            enabled = enabled,
            shapes = buttonShapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
            modifier = Modifier.weight(1f).heightIn(min = height),
        ) {
            if (busy) {
                LoadingIndicator(color = LocalContentColor.current, modifier = Modifier.size(32.dp))
            } else {
                Text(confirm, style = ButtonDefaults.textStyleFor(height))
            }
        }
    }
}

private val Need.icon: ImageVector
    get() = when (this) {
        is Need.DownloadFolder -> Icons.Rounded.FolderOpen
        is Need.Source -> when (kind) {
            SourceKind.COMMENTS -> Icons.Rounded.Forum
            SourceKind.LYRICS -> Icons.Rounded.Lyrics
            SourceKind.SONG_INFO -> Icons.Rounded.LibraryMusic
            SourceKind.TRANSLATION -> Icons.Rounded.Translate
        }
        is Need.SignIn -> Icons.Rounded.AccountCircle
        Need.LastFmPro -> Icons.Rounded.Key
        is Need.Permission -> when (permission) {
            AppPermission.OVERLAY -> Icons.Rounded.PictureInPicture
            AppPermission.NOTIFICATIONS -> Icons.Rounded.NotificationsOff
        }
        is Need.Feature -> if (id == FeatureId.SOULSEEK_SHARING) Icons.Rounded.CloudUpload else Icons.Rounded.SmartDisplay
    }

internal data class FeatureSheetTexts(val title: String, val body: String, val confirm: String)

internal fun FeatureSheetState.texts(): FeatureSheetTexts = when (val need = need) {
    is Need.DownloadFolder -> folderTexts(need.state)
    is Need.Source -> when (need.kind) {
        SourceKind.COMMENTS -> FeatureSheetTexts(
            "Where should comments come from?",
            "Pick at least one. Inami asks them when you open the comments of a song.",
            "Turn on",
        )
        SourceKind.LYRICS -> FeatureSheetTexts(
            "Where should lyrics come from?",
            "Pick at least one. Inami sends them a song's title and artist when it looks for lyrics.",
            "Turn on",
        )
        SourceKind.SONG_INFO -> FeatureSheetTexts(
            "Who fills in song info?",
            "These work well together. Inami sends them the title and artist of your songs.",
            "Turn on",
        )
        SourceKind.TRANSLATION -> FeatureSheetTexts(
            "Who translates?",
            "Pick at least one. Inami sends it the text you want translated.",
            "Turn on",
        )
    }
    is Need.SignIn -> if (need.isSoulseek && id != FeatureId.SOULSEEK) {
        FeatureSheetTexts(
            "Sign in to Soulseek",
            "Your downloads come from Soulseek, and that needs an account. They start once you're signed in.",
            "Sign in",
        )
    } else FeatureSheetTexts(
        "Sign in to ${need.service.displayName}",
        "This needs your ${need.service.displayName} account. It turns on once you're signed in.",
        "Sign in",
    )
    Need.LastFmPro -> FeatureSheetTexts(
        "Needs an API key with Last.fm Pro",
        "The key Inami uses may only sign in and scrobble. Last.fm keeps ${id.displayName} for keys from an account with " +
            "Last.fm Pro, its paid plan. If you have one, add your own key." +
            if (id == FeatureId.LAST_FM_LOVE) " If you added it already with its shared secret, sign out of Last.fm and in again." else "",
        "Open key settings",
    )
    is Need.Permission -> when (need.permission) {
        AppPermission.OVERLAY -> FeatureSheetTexts(
            "Show over other apps?",
            "Android asks for this once. Find Inami in the list and allow it, then come back.",
            "Open Android settings",
        )
        AppPermission.NOTIFICATIONS -> FeatureSheetTexts(
            "Notifications are blocked",
            "Downloads, imports and updates can't report back. The player card still shows on most phones.",
            "Open Android settings",
        )
    }
    is Need.Feature -> if (need.isSoulseek) {
        FeatureSheetTexts(
            "Turn sharing back on?",
            "Soulseek works because everyone gives back, so it stays locked while you share nothing by choice.",
            "Turn on",
        )
    } else FeatureSheetTexts(
        "Turn on ${need.id.displayName} too?",
        if (need.id == FeatureId.YOUTUBE) {
            "The songs come from YouTube. You're responsible for what you stream being legal where you live."
        } else {
            "One only works together with the other."
        },
        "Turn on both",
    )
}

private fun FeatureSheetState.folderTexts(folder: FolderState): FeatureSheetTexts {
    val confirm = need.line(id).action
    return when {
        folder == FolderState.NO_ACCESS -> FeatureSheetTexts(
            "Allow the folder again",
            "Android forgets folder access after a restore or reinstall. Confirm the same folder or pick another.",
            confirm,
        )
        folder == FolderState.MISSING -> FeatureSheetTexts(
            "The download folder is gone",
            "It may have been moved, deleted or be on a removed card. Pick another one.",
            confirm,
        )
        id == FeatureId.LIKE_DOWNLOADS -> FeatureSheetTexts(
            "Save liked songs on this phone?",
            "Inami needs a folder for them.",
            confirm,
        )
        moment == PromptMoment.FOLLOW_UP -> FeatureSheetTexts(
            "Save songs too?",
            "Streaming works now. With a folder, Inami can also keep songs on this phone.",
            confirm,
        )
        moment == PromptMoment.USE -> FeatureSheetTexts(
            "Where should songs be saved?",
            "Pick a folder once. The download starts right after.",
            confirm,
        )
        else -> FeatureSheetTexts("Where should songs be saved?", "Pick a folder once. Every download goes there.", confirm)
    }
}
