package com.tanos.inami.feature.shell.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.DiscordPresenceRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiMorphShape
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.accounts.discordStatusLine
import com.tanos.inami.model.DiscordAccount
import com.tanos.inami.model.DiscordActivityPreview
import com.tanos.inami.model.DiscordCoverState
import com.tanos.inami.model.DiscordLoginState
import com.tanos.inami.model.DiscordPresenceState
import com.tanos.inami.model.DiscordPresenceStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

internal const val DiscordSearchTitle = "Discord status"
internal const val DiscordNsfwFilterTitle = "Filter NSFW covers"

@HiltViewModel
internal class DiscordSettingsViewModel @Inject constructor(
    private val repository: DiscordPresenceRepository,
) : ViewModel() {
    val state: StateFlow<DiscordPresenceState> = repository.state

    private val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem.asStateFlow()

    private val pages = Channel<String>(Channel.CONFLATED)
    val pagesToOpen = pages.receiveAsFlow()

    private var starting = false

    fun connect() {
        if (starting) return
        starting = true
        _problem.value = null
        viewModelScope.launch {
            try {
                pages.send(repository.beginSignIn())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _problem.value = error.message ?: "Couldn't start the Discord sign-in."
            } finally {
                starting = false
            }
        }
    }

    fun browserMissing() {
        repository.cancelSignIn()
        _problem.value = "No browser is installed to open Discord's sign-in page."
    }

    fun cancelSignIn() = repository.cancelSignIn()

    fun signOut() = repository.signOut()

    fun setEnabled(enabled: Boolean) = repository.setEnabled(enabled)

    fun setFilterNsfwCovers(enabled: Boolean) = repository.setFilterNsfwCovers(enabled)

    fun retry() {
        _problem.value = null
        repository.retry()
    }
}

/** Opens Discord's sign-in page in the browser whenever [viewModel] asks for it. */
@Composable
internal fun OpenDiscordSignInPages(viewModel: DiscordSettingsViewModel) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.pagesToOpen.collect { page ->
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: ActivityNotFoundException) {
                viewModel.browserMissing()
            }
        }
    }
}

@Composable
internal fun DiscordSettingsContent(
    onOpenCoverSources: () -> Unit,
    viewModel: DiscordSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current

    OpenDiscordSignInPages(viewModel)
    var awaitingAccount by remember { mutableStateOf(false) }
    LaunchedEffect(state.login, state.account != null) {
        when {
            state.login == DiscordLoginState.Finishing -> awaitingAccount = true
            awaitingAccount && state.account != null -> {
                haptic.successPulse()
                awaitingAccount = false
            }
            state.login is DiscordLoginState.Failed -> awaitingAccount = false
        }
    }

    val account = state.account
    if (account == null) {
        Box(Modifier.settingsRole(SettingsItemRole.PLAIN).then(searchTargetModifier(DiscordSearchTitle))) {
            DiscordConnectCard(state = state, problem = problem, viewModel = viewModel)
        }
    } else {
        Box(Modifier.settingsRole(SettingsItemRole.PLAIN).then(searchTargetModifier(DiscordSearchTitle))) {
            DiscordShareSwitch(state = state, onChange = viewModel::setEnabled, onRetry = viewModel::retry)
        }
        Column(Modifier.settingsRole(SettingsItemRole.PLAIN), verticalArrangement = Arrangement.spacedBy(JoinGap)) {
            DiscordStatusHero(state)
            DiscordAccountCard(account = account, live = state.isShowing, onSignOut = viewModel::signOut)
        }
    }

    SettingsSubheader(stringResource(R.string.settings_covers))
    SettingsNavigationRow(
        icon = if (state.hasCoverSources) Icons.Rounded.Image else Icons.Rounded.HideImage,
        title = stringResource(R.string.settings_cover_sources),
        subtitle = if (state.hasCoverSources) stringResource(R.string.settings_discord_shows_the_cover_these_find) else stringResource(R.string.settings_none_are_on_so_discord_shows_no),
        onClick = onOpenCoverSources,
    )
    NsfwCoverFilterRow(checked = state.filtersNsfwCovers, onChange = viewModel::setFilterNsfwCovers)
}

/** Turning it on sends cover addresses to strangers' servers, so it says so first. */
@Composable
private fun NsfwCoverFilterRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    SwitchRow(
        title = DiscordNsfwFilterTitle,
        subtitle = stringResource(R.string.settings_discord_nsfw_filter_help),
        checked = checked,
        onCheckedChange = { on -> if (on) asking = true else onChange(false) },
        optimistic = false,
    )
    if (asking) {
        NsfwCoverFilterDialog(
            onAgree = {
                asking = false
                onChange(true)
            },
            onDismiss = { asking = false },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NsfwCoverFilterDialog(onAgree: () -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.HideImage, contentDescription = null) },
        title = { Text(stringResource(R.string.settings_discord_nsfw_filter_question), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_discord_nsfw_filter_requests))
                Text(stringResource(R.string.settings_discord_nsfw_filter_limits))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.quickClick()
                    onAgree()
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.settings_discord_nsfw_filter_agree)) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    haptic.quickClick()
                    onDismiss()
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.shell_cancel)) }
        },
    )
}

private val DiscordPresenceState.isShowing: Boolean
    get() = (status as? DiscordPresenceStatus.Live)?.showing == true

/** Signed out: one card that explains the feature and owns the whole sign-in flow. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiscordConnectCard(state: DiscordPresenceState, problem: String?, viewModel: DiscordSettingsViewModel) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val message = problem ?: (state.login as? DiscordLoginState.Failed)?.message
    val shownMessage = rememberLastShown(message)
    val finishing = state.login == DiscordLoginState.Finishing
    val cookie = MaterialShapes.Cookie9Sided.toShape()

    Surface(modifier = Modifier.fillMaxWidth(), shape = cardShapes.extraLarge, color = colors.surfaceContainerHigh) {
        RevealColumn(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            spacing = 16.dp,
        ) {
            Box(Modifier.size(88.dp).background(colors.primaryContainer, cookie), contentAlignment = Alignment.Center) {
                Icon(DiscordLogo, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(40.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.settings_your_music_on_discord), style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
                AnimatedContent(
                    targetState = when (state.login) {
                        DiscordLoginState.InBrowser -> stringResource(R.string.settings_approve_inami_on_discords_page_then_come)
                        DiscordLoginState.Finishing -> stringResource(R.string.settings_signing_you_in)
                        else -> stringResource(R.string.settings_your_profile_shows_listening_to_the)
                    },
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    label = "discordConnectLine",
                ) { line ->
                    Text(
                        line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            AnimatedVisibility(
                visible = message != null,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                Text(shownMessage.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = colors.error, textAlign = TextAlign.Center)
            }
            val height = ButtonDefaults.MediumContainerHeight
            if (state.login == DiscordLoginState.InBrowser) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = {
                            haptic.quickClick()
                            viewModel.connect()
                        },
                        modifier = Modifier.weight(1f).height(height),
                        shapes = buttonShapesFor(height),
                    ) { Text(stringResource(R.string.settings_open_discord_again), style = ButtonDefaults.textStyleFor(height)) }
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            viewModel.cancelSignIn()
                        },
                        modifier = Modifier.height(height),
                        shapes = buttonShapesFor(height),
                    ) { Text(stringResource(R.string.shell_cancel), style = ButtonDefaults.textStyleFor(height)) }
                }
            } else {
                Button(
                    onClick = {
                        haptic.quickClick()
                        viewModel.connect()
                    },
                    enabled = !finishing,
                    modifier = Modifier.fillMaxWidth().height(height),
                    shapes = buttonShapesFor(height),
                ) {
                    if (finishing) {
                        LoadingIndicator(Modifier.size(32.dp))
                    } else {
                        Icon(DiscordLogo, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                        Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                        Text(stringResource(R.string.settings_connect_discord), style = ButtonDefaults.textStyleFor(height))
                    }
                }
            }
        }
    }
}

private val HeroCorner = 28.dp
private val HeroPadding = 16.dp

private val JoinCorner = 4.dp
private val JoinGap = 3.dp

/** inner = outer − padding. */
private val CoverShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(HeroCorner - HeroPadding)

/** The status card and the account tile read as one block: round outside, tight where they meet. */
private val HeroShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(topStart = HeroCorner, topEnd = HeroCorner, bottomStart = JoinCorner, bottomEnd = JoinCorner)
private val AccountShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(topStart = JoinCorner, topEnd = JoinCorner, bottomStart = HeroCorner, bottomEnd = HeroCorner)

/** The page's hero: the card exactly as Discord draws it, lit up while it is on the profile. */
@Composable
private fun DiscordStatusHero(state: DiscordPresenceState) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val showing = state.isShowing
    val container by animateColorAsState(
        if (showing) colors.primaryContainer else colors.surfaceContainerHigh,
        motion.effects(),
        label = "discordHeroContainer",
    )
    val content by animateColorAsState(
        if (showing) colors.onPrimaryContainer else colors.onSurface,
        motion.effects(),
        label = "discordHeroContent",
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HeroShape,
        color = container,
        contentColor = content,
    ) {
        AnimatedContent(
            targetState = heroKind(state),
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            contentKey = { it::class },
            label = "discordHero",
        ) { kind ->
            when (kind) {
                is HeroKind.Card -> HeroCard(kind.preview, showing)
                is HeroKind.Empty -> HeroEmpty(kind.title, kind.message)
            }
        }
    }
}

private sealed interface HeroKind {
    data class Card(val preview: DiscordActivityPreview) : HeroKind
    data class Empty(val title: String, val message: String) : HeroKind
}

private fun heroKind(state: DiscordPresenceState): HeroKind {
    val preview = state.preview
    return when {
        !state.enabled -> HeroKind.Empty("Sharing is off", "Turn it on below and your profile follows what you play.")
        state.status == DiscordPresenceStatus.Offline -> HeroKind.Empty("You're offline", "Your status comes back when you're online.")
        preview == null -> HeroKind.Empty("Nothing playing", "Play a song and it shows up here and on your profile.")
        else -> HeroKind.Card(preview)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeroEmpty(title: String, message: String) {
    val colors = MaterialTheme.colorScheme
    val cookie = MaterialShapes.Cookie9Sided.toShape()
    Row(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(64.dp).background(colors.secondaryContainer, cookie), contentAlignment = Alignment.Center) {
            Icon(DiscordLogo, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeroCard(preview: DiscordActivityPreview, showing: Boolean) {
    Column(Modifier.fillMaxWidth().padding(HeroPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(DiscordLogo, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = stringResource(R.string.settings_listening_to, preview.artist),
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            LiveBadge(showing)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            HeroCover(preview)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(preview.title, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(preview.artist, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                coverNote(preview.cover)?.let { note ->
                    Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
        if (preview.playing) {
            HeroProgress(preview)
        } else {
            Text(stringResource(R.string.settings_hidden_from_your_profile_while_paused), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun LiveBadge(showing: Boolean) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val container by animateColorAsState(if (showing) colors.primary else colors.surfaceContainerHighest, motion.effects(), label = "discordBadge")
    val content by animateColorAsState(if (showing) colors.onPrimary else colors.onSurfaceVariant, motion.effects(), label = "discordBadgeText")
    Text(
        text = if (showing) stringResource(R.string.settings_live) else stringResource(R.string.settings_paused),
        style = MaterialTheme.typography.labelMedium,
        color = content,
        modifier = Modifier.background(container, badgeShape).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private fun coverNote(cover: DiscordCoverState): String? = when (cover) {
    DiscordCoverState.FOUND -> null
    DiscordCoverState.SEARCHING -> "Looking for the cover"
    DiscordCoverState.CHECKING -> "Checking the cover"
    DiscordCoverState.UNCHECKED -> "Couldn't check this cover, so it's shown"
    DiscordCoverState.FILTERED -> "NSFW cover hidden"
    DiscordCoverState.NOT_FOUND -> "No cover found online"
    DiscordCoverState.NO_SOURCES -> "No cover source is on"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeroCover(preview: DiscordActivityPreview) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(104.dp).background(colors.surfaceContainerHighest, CoverShape), contentAlignment = Alignment.Center) {
        when (preview.cover) {
            DiscordCoverState.FOUND, DiscordCoverState.UNCHECKED -> ArtworkImage(
                model = preview.coverUrl,
                contentDescription = stringResource(R.string.settings_cover_shown_on_discord),
                modifier = Modifier.fillMaxSize(),
                shape = CoverShape,
            )
            DiscordCoverState.SEARCHING, DiscordCoverState.CHECKING -> LoadingIndicator(Modifier.size(48.dp))
            DiscordCoverState.FILTERED -> {
                val description = stringResource(R.string.settings_discord_white_cover)
                // The picture Discord gets is white in every theme.
                Box(Modifier.fillMaxSize().background(Color.White, CoverShape).semantics { contentDescription = description })
            }
            DiscordCoverState.NOT_FOUND, DiscordCoverState.NO_SOURCES ->
                Icon(Icons.Rounded.HideImage, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeroProgress(preview: DiscordActivityPreview) {
    val start = preview.startedAtMs ?: return
    val end = preview.endsAtMs
    val now by produceState(System.currentTimeMillis(), start, end) {
        while (true) {
            value = System.currentTimeMillis()
            delay(PROGRESS_TICK_MS)
        }
    }
    val timeColor = LocalContentColor.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val elapsed = if (end != null) (now - start).coerceAtMost(end - start) else now - start
        Text(clock(elapsed), style = MaterialTheme.typography.labelMedium, color = timeColor)
        if (end != null && end > start) {
            LinearWavyProgressIndicator(
                progress = { ((now - start).toFloat() / (end - start)).coerceIn(0f, 1f) },
                modifier = Modifier.weight(1f),
            )
            Text(clock(end - start), style = MaterialTheme.typography.labelMedium, color = timeColor)
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiscordShareSwitch(state: DiscordPresenceState, onChange: (Boolean) -> Unit, onRetry: () -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val enabled = state.enabled
    val failed = state.status is DiscordPresenceStatus.Failed || state.status is DiscordPresenceStatus.Reconnecting
    val container by animateColorAsState(
        if (enabled) colors.secondaryContainer else colors.surfaceContainerHigh,
        motion.effects(),
        label = "discordShareSwitch",
    )
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Switch },
        shape = cardShapes.extraLarge,
        color = container,
        onClick = {
            haptic.toggleSwitch()
            onChange(!enabled)
        },
    ) {
        RevealColumn(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), spacing = 12.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_share_on_discord), style = MaterialTheme.typography.titleMediumEmphasized)
                    AnimatedContent(
                        targetState = discordStatusLine(state),
                        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                        label = "discordStatusLine",
                    ) { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (failed) colors.error else colors.onSurfaceVariant,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                InamiSwitch(checked = enabled, onCheckedChange = null)
            }
            AnimatedVisibility(
                visible = enabled && failed,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        onRetry()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.shell_try_again))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiscordAccountCard(account: DiscordAccount, live: Boolean, onSignOut: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    Surface(modifier = Modifier.fillMaxWidth(), shape = AccountShape, color = colors.surfaceContainerHigh) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DiscordAvatar(account.avatarUrl, live)
            Column(Modifier.weight(1f)) {
                Text(account.shownName, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (account.username.isNotBlank()) {
                    Text(
                        "@${account.username}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            OutlinedButton(
                onClick = {
                    haptic.quickClick()
                    onSignOut()
                },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.settings_log_out))
            }
        }
    }
}

/** Circle at rest, nine-sided cookie while the song is on the profile; the morph runs at draw time. */
@Composable
private fun DiscordAvatar(avatarUrl: String?, live: Boolean) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val progress by animateFloatAsState(if (live) 1f else 0f, motion.spatial(), label = "discordAvatarMorph")
    Box(
        modifier = Modifier
            .size(56.dp)
            .graphicsLayer {
                shape = InamiMorphShape(morph, progress.coerceIn(0f, 1f))
                clip = true
            }
            .background(colors.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (avatarUrl != null) {
            ArtworkImage(
                model = avatarUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                shape = RectangleShape,
                fallbackIcon = { Icon(Icons.Rounded.Person, contentDescription = null, tint = colors.onSecondaryContainer) },
            )
        } else {
            Icon(DiscordLogo, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(24.dp))
        }
    }
}

private fun clock(ms: Long): String {
    val total = ms.coerceAtLeast(0L) / 1_000L
    val hours = total / 3_600
    val minutes = (total % 3_600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

private const val PROGRESS_TICK_MS = 1_000L
