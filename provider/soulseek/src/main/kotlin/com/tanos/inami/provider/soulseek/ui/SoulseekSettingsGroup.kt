package com.tanos.inami.provider.soulseek.ui

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.material3.IconButtonDefaults
import com.tanos.inami.feature.shell.settings.SoulseekSettingsUiState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.HiddenUploader
import com.tanos.inami.feature.shell.SoulseekUploadersViewModel
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.provider.soulseek.ui.community.SoulseekCommunityViewModel
import com.tanos.inami.provider.soulseek.ui.community.presenceLine
import com.tanos.inami.provider.ui.LocalOpenProviderRoute
import com.tanos.inami.provider.ui.PeerMessages
import com.tanos.inami.provider.ui.PeerSharing
import kotlinx.coroutines.delay

/**
 * Everything Soulseek needs while it is enabled, as one segmented list: the account, the community rules and the
 * uploaders the user hid. Each item leads with its own shaped badge so the three read apart at a glance; the rules
 * and the block list fold into a one-line summary until opened.
 */
@Composable
internal fun SoulseekSettingsGroup(
    account: SoulseekSettingsUiState,
    savedUsername: String,
    onSignIn: (username: String, password: String) -> Unit,
    onSignOut: () -> Unit,
    uploadersViewModel: SoulseekUploadersViewModel = hiltViewModel(),
    communityViewModel: SoulseekCommunityViewModel = hiltViewModel(),
) {
    val hidden by uploadersViewModel.hiddenUploaders.collectAsStateWithLifecycle()
    val community by communityViewModel.state.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(SEGMENT_GAP)) {
        AccountSegment(
            account = account,
            savedUsername = savedUsername,
            onSignIn = onSignIn,
            onSignOut = onSignOut,
            shape = segmentShape(SegmentPosition.FIRST),
        )
        if (account.connectedUsername != null) {
            CommunitySegment(
                title = "Sharing",
                supporting = presenceLine(community.phase, community.share, community.sharingOn),
                badgeShape = MaterialShapes.Square.toShape(),
                icon = Icons.Rounded.CloudUpload,
                route = PeerSharing,
            )
            CommunitySegment(
                title = "Messages",
                supporting = if (community.unread > 0) "${community.unread} unread" else "Uploaders, rooms and your wishlist",
                badgeShape = MaterialShapes.Cookie6Sided.toShape(),
                icon = Icons.AutoMirrored.Rounded.Chat,
                route = PeerMessages,
                count = community.unread,
            )
        }
        RulesSegment(shape = segmentShape(SegmentPosition.MIDDLE))
        BlockListSegment(
            uploaders = hidden,
            onShow = uploadersViewModel::show,
            shape = segmentShape(SegmentPosition.LAST),
        )
    }
}

private enum class SegmentPosition { FIRST, MIDDLE, LAST }

private fun segmentShape(position: SegmentPosition): Shape = when (position) {
    SegmentPosition.FIRST -> RoundedCornerShape(OUTER_CORNER, OUTER_CORNER, INNER_CORNER, INNER_CORNER)
    SegmentPosition.MIDDLE -> RoundedCornerShape(INNER_CORNER)
    SegmentPosition.LAST -> RoundedCornerShape(INNER_CORNER, INNER_CORNER, OUTER_CORNER, OUTER_CORNER)
}

@Composable
private fun Segment(shape: Shape, content: @Composable () -> Unit) {
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        content()
    }
}

/** Leading badge: an expressive shape behind an icon or initial, one container colour per item. */
@Composable
private fun Badge(shape: Shape, container: Color, content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(BADGE_SIZE).background(container, shape),
    ) { content() }
}

@Composable
private fun SegmentHeader(
    badge: @Composable () -> Unit,
    title: String,
    supporting: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
    ) {
        badge()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing()
    }
}

@Composable
private fun ExpandChevron(expanded: Boolean) {
    val motion = InamiMotion.current
    val turn by animateFloatAsState(if (expanded) 180f else 0f, motion.spatial(), label = "Soulseek segment chevron")
    Icon(
        Icons.Rounded.ExpandMore,
        contentDescription = if (expanded) "Collapse" else "Expand",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.graphicsLayer { rotationZ = turn },
    )
}

@Composable
private fun Expandable(visible: Boolean, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) { content() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccountSegment(
    account: SoulseekSettingsUiState,
    savedUsername: String,
    onSignIn: (String, String) -> Unit,
    onSignOut: () -> Unit,
    shape: Shape,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val signedInAs = account.connectedUsername
    var formOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(signedInAs) { if (signedInAs != null) formOpen = false }
    Segment(shape) {
        Column {
            SegmentHeader(
                badge = {
                    Badge(MaterialShapes.Cookie9Sided.toShape(), MaterialTheme.colorScheme.primaryContainer) {
                        AnimatedContent(
                            targetState = signedInAs,
                            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.effects()) },
                            label = "Soulseek avatar",
                        ) { name ->
                            if (name == null) {
                                Icon(
                                    Icons.Rounded.PersonOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            } else {
                                Text(
                                    name.take(1).uppercase(),
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                },
                title = signedInAs ?: "Not signed in",
                supporting = if (signedInAs != null) {
                    "Signed in"
                } else {
                    "Sign in with the account from your Soulseek client."
                },
            ) {
                when {
                    signedInAs != null -> OutlinedButton(
                        onClick = {
                            haptic.quickClick()
                            onSignOut()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Sign out") }
                    !formOpen -> FilledTonalButton(
                        onClick = {
                            haptic.quickClick()
                            formOpen = true
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Sign in") }
                }
            }
            Expandable(visible = signedInAs == null && formOpen) {
                SignInForm(
                    account = account,
                    savedUsername = savedUsername,
                    onSignIn = onSignIn,
                    onCancel = { formOpen = false },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SignInForm(
    account: SoulseekSettingsUiState,
    savedUsername: String,
    onSignIn: (String, String) -> Unit,
    onCancel: () -> Unit,
) {
    var username by rememberSaveable(savedUsername) { mutableStateOf(savedUsername) }
    var password by remember { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val focus = LocalFocusManager.current
    val canSubmit = username.isNotBlank() && password.isNotEmpty() && !account.isLoggingIn
    val submit = {
        if (canSubmit) {
            haptic.quickClick()
            focus.clearFocus()
            onSignIn(username, password)
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            singleLine = true,
            enabled = !account.isLoggingIn,
            shape = RoundedCornerShape(FIELD_CORNER),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            enabled = !account.isLoggingIn,
            shape = RoundedCornerShape(FIELD_CORNER),
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                InamiTooltip(if (showPassword) "Hide password" else "Show password") {
                    IconButton(onClick = { showPassword = !showPassword }, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showPassword) "Hide password" else "Show password",
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Expandable(visible = account.status != null && !account.isLoggingIn) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(FIELD_CORNER))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    account.status.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel, enabled = !account.isLoggingIn, shapes = ButtonDefaults.shapes()) {
                Text("Cancel")
            }
            Button(
                onClick = submit,
                enabled = canSubmit,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f),
            ) {
                AnimatedContent(targetState = account.isLoggingIn, label = "Soulseek sign-in progress") { signingIn ->
                    if (signingIn) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LoadingIndicator(modifier = Modifier.size(20.dp))
                            Text("Signing in…")
                        }
                    } else {
                        Text("Sign in")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun RulesSegment(shape: Shape) {
    val haptic = LocalHapticController.current
    val uriHandler = LocalUriHandler.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    Segment(shape) {
        Column {
            SegmentHeader(
                badge = {
                    Badge(MaterialShapes.Clover4Leaf.toShape(), MaterialTheme.colorScheme.tertiaryContainer) {
                        Icon(
                            Icons.Rounded.VolunteerActivism,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                },
                title = "Soulseek lives on sharing",
                supporting = "Share back, keep it legal, respect uploaders",
                onClick = {
                    haptic.quickClick()
                    expanded = !expanded
                },
            ) { ExpandChevron(expanded) }
            Expandable(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                ) {
                    RuleLine(Icons.Rounded.CloudUpload, SOULSEEK_RULES[0])
                    RuleLine(Icons.Rounded.Gavel, SOULSEEK_RULES[1])
                    RuleLine(Icons.Rounded.HourglassTop, SOULSEEK_RULES[2])
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RULE_LINKS.forEach { (label, url) ->
                            AssistChip(
                                onClick = {
                                    haptic.quickClick()
                                    uriHandler.openUri(url)
                                },
                                label = { Text(label) },
                                trailingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommunitySegment(title: String, supporting: String, badgeShape: Shape, icon: ImageVector, route: NavKey, count: Int = 0) {
    val haptic = LocalHapticController.current
    val openRoute = LocalOpenProviderRoute.current
    Segment(segmentShape(SegmentPosition.MIDDLE)) {
        SegmentHeader(
            badge = {
                Badge(badgeShape, MaterialTheme.colorScheme.secondaryContainer) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            },
            title = title,
            supporting = supporting,
            onClick = {
                haptic.quickClick()
                openRoute(route)
            },
        ) {
            if (count > 0) {
                Badge(MaterialTheme.shapes.extraLarge, MaterialTheme.colorScheme.primary) {
                    Text(if (count > 99) "99+" else count.toString(), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMediumEmphasized)
                }
            } else {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RuleLine(icon: ImageVector, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
        Box(modifier = Modifier.size(BADGE_SIZE), contentAlignment = Alignment.TopCenter) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun BlockListSegment(uploaders: List<HiddenUploader>, onShow: (HiddenUploader) -> Unit, shape: Shape) {
    val haptic = LocalHapticController.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val blocked = uploaders.count { it.ignoredUntilMs == null }
    val ignored = uploaders.size - blocked
    val summary = when {
        uploaders.isEmpty() -> "No one hidden from your results"
        ignored == 0 -> "$blocked blocked"
        blocked == 0 -> "$ignored ignored for now"
        else -> "$blocked blocked, $ignored ignored for now"
    }
    val hasIgnored = ignored > 0
    val now by produceState(System.currentTimeMillis(), hasIgnored) {
        while (hasIgnored) {
            delay(CLOCK_TICK_MS)
            value = System.currentTimeMillis()
        }
    }
    Segment(shape) {
        Column {
            SegmentHeader(
                badge = {
                    Badge(MaterialShapes.Square.toShape(), MaterialTheme.colorScheme.secondaryContainer) {
                        Icon(
                            Icons.Rounded.Block,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                },
                title = "Blocked uploaders",
                supporting = summary,
                onClick = {
                    haptic.quickClick()
                    expanded = !expanded
                },
            ) { ExpandChevron(expanded) }
            Expandable(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(SEGMENT_GAP),
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                ) {
                    if (uploaders.isEmpty()) {
                        Text(
                            "Uploaders you ignored or blocked from a playback error",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                    uploaders.forEachIndexed { index, uploader ->
                        key(uploader.name, uploader.ignoredUntilMs == null) {
                            HiddenUploaderRow(
                                uploader = uploader,
                                nowMs = now,
                                shape = innerRowShape(index, uploaders.size),
                                onShow = {
                                    haptic.quickClick()
                                    onShow(uploader)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun innerRowShape(index: Int, count: Int): Shape {
    val top = if (index == 0) INNER_ROW_OUTER_CORNER else INNER_CORNER
    val bottom = if (index == count - 1) INNER_ROW_OUTER_CORNER else INNER_CORNER
    return RoundedCornerShape(top, top, bottom, bottom)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HiddenUploaderRow(uploader: HiddenUploader, nowMs: Long, shape: Shape, onShow: () -> Unit) {
    val ignoredUntil = uploader.ignoredUntilMs
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Icon(
                if (ignoredUntil == null) Icons.Rounded.Block else Icons.Rounded.Timer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(uploader.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (ignoredUntil == null) "Blocked" else "Ignored, back in ${minutesLeft(ignoredUntil, nowMs)} min",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onShow, shapes = ButtonDefaults.shapes()) {
                Text(if (ignoredUntil == null) "Unblock" else "Show again")
            }
        }
    }
}

private fun minutesLeft(untilMs: Long, nowMs: Long): Long =
    ((untilMs - nowMs + MINUTE_MS - 1) / MINUTE_MS).coerceAtLeast(1L)

private val RULE_LINKS = listOf(
    "Rules" to SOULSEEK_RULES_URL,
    "Official client" to SOULSEEK_CLIENT_URL,
    "Support Soulseek" to SOULSEEK_DONATE_URL,
)

private val SEGMENT_GAP = 2.dp
private val OUTER_CORNER = 20.dp
private val INNER_CORNER = 4.dp
private val INNER_ROW_OUTER_CORNER = 16.dp
private val FIELD_CORNER = 16.dp
private val BADGE_SIZE = 40.dp
private const val MINUTE_MS = 60_000L
private const val CLOCK_TICK_MS = 30_000L
