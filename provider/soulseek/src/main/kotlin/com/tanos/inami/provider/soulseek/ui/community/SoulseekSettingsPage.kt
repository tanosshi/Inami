package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.HiddenUploader
import com.tanos.inami.feature.shell.SoulseekUploadersViewModel
import com.tanos.inami.feature.shell.settings.SettingsActionRow
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SoulseekSettingsUiState
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.provider.soulseek.ui.LinkChip
import com.tanos.inami.provider.soulseek.ui.SOULSEEK_CLIENT_URL
import com.tanos.inami.provider.soulseek.ui.SOULSEEK_DONATE_URL
import com.tanos.inami.provider.soulseek.ui.SOULSEEK_RULES
import com.tanos.inami.provider.soulseek.ui.SOULSEEK_RULES_URL
import com.tanos.inami.provider.soulseek.ui.SoulseekAccountViewModel
import com.tanos.inami.provider.soulseek.ui.SoulseekEnableDialog
import com.tanos.inami.provider.soulseek.ui.SoulseekSignInForm
import com.tanos.inami.provider.soulseek.ui.SoulseekUsage
import com.tanos.inami.provider.ui.HigherQualitySongs
import com.tanos.inami.provider.ui.LocalOpenProviderRoute
import com.tanos.inami.provider.ui.PeerMessages
import com.tanos.inami.provider.ui.PeerSharedSongs
import com.tanos.inami.provider.ui.PeerSharing
import kotlinx.coroutines.delay

/** Everything about Soulseek in one place. Its rows are direct children of the settings page, which groups them. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekSettingsPage(
    accountViewModel: SoulseekAccountViewModel = hiltViewModel(),
    communityViewModel: SoulseekCommunityViewModel = hiltViewModel(),
    uploadersViewModel: SoulseekUploadersViewModel = hiltViewModel(),
) {
    val usage = accountViewModel.usage.collectAsStateWithLifecycle().value ?: return
    val community by communityViewModel.state.collectAsStateWithLifecycle()
    val standing = community.standing ?: return
    val account by accountViewModel.account.collectAsStateWithLifecycle()
    val savedUsername by accountViewModel.savedUsername.collectAsStateWithLifecycle()
    val hidden by uploadersViewModel.hiddenUploaders.collectAsStateWithLifecycle()
    val openRoute = LocalOpenProviderRoute.current
    val haptic = LocalHapticController.current
    val signedInAs = account.connectedUsername
    var formOpen by rememberSaveable { mutableStateOf(false) }
    var askRules by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(signedInAs) { if (signedInAs != null) formOpen = false }
    LaunchedEffect(askRules) { if (askRules) haptic.sectionOpen() }

    if (askRules) {
        SoulseekEnableDialog(
            onConfirm = {
                askRules = false
                accountViewModel.setEnabled(true)
                if (signedInAs == null) formOpen = true
            },
            onDismiss = { askRules = false },
        )
    }

    SettingsPlainItem {
        SoulseekStandingCard(
            state = community.copy(enabled = usage.any),
            standing = standing,
            formOpen = formOpen,
            onStep = { step ->
                when (step) {
                    SoulseekStep.TURN_ON -> askRules = true
                    SoulseekStep.SIGN_IN -> formOpen = true
                    SoulseekStep.TURN_SHARING_ON -> communityViewModel.turnSharingOn()
                    SoulseekStep.SHARE_SONGS -> openRoute(PeerSharing)
                }
            },
            onReclaim = communityViewModel::reclaim,
        ) {
            SoulseekSignInForm(
                account = account,
                savedUsername = savedUsername,
                submitLabel = "Sign in",
                onSignIn = { username, password -> accountViewModel.signIn(username, password) },
                onCancel = { formOpen = false },
            )
        }
    }
    SwitchRow(
        title = "Soulseek",
        subtitle = "Search, stream and download from Soulseek",
        checked = usage.any,
        onCheckedChange = { wantOn -> if (wantOn) askRules = true else accountViewModel.turnOff() },
        optimistic = false,
    )
    SettingsRevealedRows(visible = usage.any) { UsageRows(usage, accountViewModel) }
    if (signedInAs != null) AccountRow(signedInAs, account, onSignOut = accountViewModel::signOut)
    SettingsRevealedRows(visible = usage.any) {
        SettingsSubheader("Your library")
        LinkRow(
            title = "Upgrade to lossless",
            subtitle = "Replace lossy files with Soulseek copies",
            icon = Icons.Rounded.HighQuality,
            shape = MaterialShapes.Gem.toShape(),
            onClick = { openRoute(HigherQualitySongs) },
        )
        CommunityRows(community, onOpen = openRoute)
        RulesRows()
        BlockedRows(uploaders = hidden, onShow = uploadersViewModel::show)
        ReplayCacheSection()
    }
}

@Composable
private fun UsageRows(usage: SoulseekUsage, viewModel: SoulseekAccountViewModel) {
    SwitchRow(
        title = "Soulseek results in search",
        subtitle = "Shared files appear next to YouTube and SoundCloud results",
        checked = usage.search,
        onCheckedChange = viewModel::setSearchEnabled,
    )
    SwitchRow(
        title = "Play songs through Soulseek",
        subtitle = when {
            !usage.catalogAvailable && usage.streaming -> "Paused: turn on YouTube or SoundCloud so search has songs to play"
            !usage.catalogAvailable -> "Needs YouTube or SoundCloud on for search results"
            else -> "Songs play from a matching shared file. YouTube or SoundCloud take over if nobody sends it within 8 s"
        },
        checked = usage.streaming,
        enabled = usage.catalogAvailable || usage.streaming,
        onCheckedChange = viewModel::setStreamingEnabled,
    )
}

@Composable
private fun AccountRow(name: String, account: SoulseekSettingsUiState, onSignOut: () -> Unit) {
    SettingsSubheader("Account")
    SettingsActionRow(
        title = "Soulseek account",
        subtitle = account.status ?: "Signed in as $name",
        actionLabel = "Sign out",
        onClick = onSignOut,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CommunityRows(state: CommunityState, onOpen: (NavKey) -> Unit) {
    SettingsSubheader("Community")
    LinkRow(
        title = "Sharing",
        subtitle = "Folders, upload limits and who is downloading",
        icon = Icons.Rounded.CloudUpload,
        shape = MaterialShapes.Square.toShape(),
        count = state.activeUploads,
        onClick = { onOpen(PeerSharing) },
    )
    LinkRow(
        title = "Shared songs",
        subtitle = sharedSongsLine(state.share),
        icon = Icons.Rounded.LibraryMusic,
        shape = MaterialShapes.Cookie7Sided.toShape(),
        onClick = { onOpen(PeerSharedSongs) },
    )
    LinkRow(
        title = "Messages and rooms",
        subtitle = if (state.unread > 0) "${state.unread} unread" else "Uploaders, chat rooms and your wishlist",
        icon = Icons.AutoMirrored.Rounded.Chat,
        shape = MaterialShapes.Cookie6Sided.toShape(),
        count = state.unread,
        onClick = { onOpen(PeerMessages) },
    )
}

@Composable
private fun LinkRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    shape: Shape,
    onClick: () -> Unit,
    count: Int = 0,
    trailing: @Composable () -> Unit = {
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    },
) {
    val colors = MaterialTheme.colorScheme
    SettingsNavigationRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        leading = {
            ShapeBadge(shape, colors.secondaryContainer) {
                Icon(icon, contentDescription = null, tint = colors.onSecondaryContainer)
            }
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TrailingCount(count)
                trailing()
            }
        },
    )
}

@Composable
private fun ExpandChevron(expanded: Boolean) {
    val turn by animateFloatAsState(if (expanded) 180f else 0f, InamiMotion.current.fastSpatial(), label = "chevron")
    Icon(
        Icons.Rounded.ExpandMore,
        contentDescription = if (expanded) "Collapse" else "Expand",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.graphicsLayer { rotationZ = turn },
    )
}

@Composable
private fun Unfolding(visible: Boolean, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) { content() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RulesRows() {
    val haptic = LocalHapticController.current
    val uriHandler = LocalUriHandler.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    LinkRow(
        title = "Soulseek lives on sharing",
        subtitle = "Share back, keep it legal, respect uploaders",
        icon = Icons.Rounded.VolunteerActivism,
        shape = MaterialShapes.Clover4Leaf.toShape(),
        onClick = { expanded = !expanded },
        trailing = { ExpandChevron(expanded) },
    )
    Unfolding(expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(Icons.Rounded.CloudUpload, Icons.Rounded.Gavel, Icons.Rounded.HourglassTop)
                .zip(SOULSEEK_RULES)
                .forEach { (icon, rule) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                        Text(rule, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RULE_LINKS.forEach { (label, url) ->
                    LinkChip(label) {
                        haptic.quickClick()
                        runCatching { uriHandler.openUri(url) }
                    }
                }
            }
        }
    }
}

/** Gone while nobody is hidden: uploaders get here from a playback error, not from this page. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BlockedRows(uploaders: List<HiddenUploader>, onShow: (HiddenUploader) -> Unit) {
    if (uploaders.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val blocked = uploaders.count { it.ignoredUntilMs == null }
    val ignored = uploaders.size - blocked
    val now by produceState(System.currentTimeMillis(), ignored > 0) {
        while (ignored > 0) {
            delay(CLOCK_TICK_MS)
            value = System.currentTimeMillis()
        }
    }
    LinkRow(
        title = "Blocked uploaders",
        subtitle = listOfNotNull(
            "$blocked blocked".takeIf { blocked > 0 },
            "$ignored ignored for now".takeIf { ignored > 0 },
        ).joinToString(),
        icon = Icons.Rounded.Block,
        shape = MaterialShapes.Square.toShape(),
        onClick = { expanded = !expanded },
        trailing = { ExpandChevron(expanded) },
    )
    Unfolding(expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            uploaders.forEach { uploader ->
                key(uploader.name, uploader.ignoredUntilMs == null) {
                    HiddenUploaderRow(uploader, now, onShow = { onShow(uploader) })
                }
            }
        }
    }
}

@Composable
private fun HiddenUploaderRow(uploader: HiddenUploader, nowMs: Long, onShow: () -> Unit) {
    val haptic = LocalHapticController.current
    val ignoredUntil = uploader.ignoredUntilMs
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            if (ignoredUntil == null) Icons.Rounded.Block else Icons.Rounded.Timer,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(uploader.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (ignoredUntil == null) "Blocked" else "Ignored, back in ${minutesLeft(ignoredUntil, nowMs)} min",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = {
                haptic.quickClick()
                onShow()
            },
            shapes = ButtonDefaults.shapes(),
        ) { Text(if (ignoredUntil == null) "Unblock" else "Show again") }
    }
}

private fun minutesLeft(untilMs: Long, nowMs: Long): Long = ((untilMs - nowMs + MINUTE_MS - 1) / MINUTE_MS).coerceAtLeast(1L)

private val RULE_LINKS = listOf(
    "Rules" to SOULSEEK_RULES_URL,
    "Official client" to SOULSEEK_CLIENT_URL,
    "Support Soulseek" to SOULSEEK_DONATE_URL,
)

private const val MINUTE_MS = 60_000L
private const val CLOCK_TICK_MS = 30_000L
