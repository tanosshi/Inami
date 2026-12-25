package com.tanos.inami.feature.shell.settings

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import com.tanos.inami.feature.shell.health.SheetButtons
import com.tanos.inami.feature.shell.health.SheetHeader
import com.tanos.inami.feature.shell.profile.ProfileViewModel
import com.tanos.inami.model.FeatureId
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LastFmPreferences
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.ProfileUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URLEncoder
import java.text.NumberFormat
import javax.inject.Inject
import kotlinx.coroutines.launch

internal const val SCROBBLE_TITLE = "Scrobble what I play"
internal const val LASTFM_DATA_TITLE = "Use Last.fm data"
private const val HISTORY_TITLE = "Import history"

@HiltViewModel
class LastFmPreferencesViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    fun update(transform: (LastFmPreferences) -> LastFmPreferences) {
        viewModelScope.launch { settingsRepository.updateLastFmPreferences(transform) }
    }
}

@Composable
internal fun LastFmSettings(
    settings: AppSettings,
    settingsViewModel: SettingsViewModel,
    onConnect: () -> Unit,
    profiles: ProfileViewModel = hiltViewModel(),
    viewModel: LastFmPreferencesViewModel = hiltViewModel(),
    accessViewModel: LastFmAccessViewModel = hiltViewModel(),
) {
    val profile by profiles.profileUiState.collectAsStateWithLifecycle()
    var signingOut by rememberSaveable { mutableStateOf(false) }
    val preferences = settings.lastFm
    val access by accessViewModel.access.collectAsStateWithLifecycle()
    val keySave by accessViewModel.save.collectAsStateWithLifecycle()
    var keySheetOpen by rememberSaveable { mutableStateOf(false) }
    val openKeySheet = {
        accessViewModel.clearRejection()
        keySheetOpen = true
    }

    LastFmAccessNotices(access = access, onAddKey = openKeySheet, onResume = accessViewModel::resume)

    Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        LastFmAccountHero(profile, onConnect = onConnect, onSignOut = { signingOut = true })
    }
    if (signingOut) {
        SignOutSheet(
            onSignOut = {
                signingOut = false
                profiles.signOut()
            },
            onDismiss = { signingOut = false },
        )
    }

    if (keySheetOpen) {
        LastFmApiKeySheet(
            signedIn = profile.isLoggedIn,
            saveState = keySave,
            onSave = accessViewModel::saveOwnKey,
            onEdited = accessViewModel::clearRejection,
            onCancelCheck = accessViewModel::cancelSave,
            onDismiss = {
                accessViewModel.cancelSave()
                keySheetOpen = false
            },
        )
    }

    SettingsSubheader("Scrobbling")
    ScrobbleMasterSwitch(
        enabled = settings.scrobblingEnabled,
        connected = profile.isLoggedIn,
        onChange = settingsViewModel::setScrobblingEnabled,
    )
    ScrobbleRules(preferences, enabled = settings.scrobblingEnabled, onChange = viewModel::update)

    SettingsSubheader(HISTORY_TITLE)
    Box(Modifier.settingsRole(SettingsItemRole.PLAIN).then(searchTargetModifier(HISTORY_TITLE, MaterialTheme.shapes.extraLarge))) {
        LastFmHistorySettings(username = profile.username.takeIf { profile.isLoggedIn }, connected = profile.isLoggedIn)
    }
    SettingsSubheader("Last.fm in your library")
    Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        LastFmSurfacesCard(
            enabled = settings.networking.lastFmTrackingEnabled,
            connected = profile.isLoggedIn,
            preferences = preferences,
            onEnabledChange = settingsViewModel::setLastFmTrackingEnabled,
            onToggle = { surface, visible ->
                viewModel.update {
                    it.copy(hiddenSurfaces = if (visible) it.hiddenSurfaces - surface else it.hiddenSurfaces + surface)
                }
            },
        )
    }

    if (LocalProviders.current.supports(ProviderCapability.STREAM)) {
        SettingsSubheader("Your Last.fm favourites")
        LastFmLibraryImportSettings(connected = profile.isLoggedIn && settings.networking.lastFmTrackingEnabled)
    }

    SettingsSubheader("Profile")
    SwitchRow(
        title = "Profile picture in top bar",
        subtitle = "Replaces the settings button while you're signed in",
        checked = settings.replaceSettingsWithProfile && profile.isLoggedIn,
        onCheckedChange = settingsViewModel::setReplaceSettingsWithProfile,
        feature = FeatureId.PROFILE_BUTTON,
    )

    SettingsAdvancedSection(stateKey = "lastFm", titles = setOf("API key")) {
        SettingsPlainItem {
            Box(searchTargetModifier("API key", MaterialTheme.shapes.extraLarge, onCard = true)) {
                LastFmApiKeyCard(access = access, onAddKey = openKeySheet, onUseBuiltIn = accessViewModel::useBuiltInKey)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LastFmAccountHero(profile: ProfileUiState, onConnect: () -> Unit, onSignOut: () -> Unit) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (profile.isLoggedIn) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (profile.isLoggedIn) colors.onPrimaryContainer else colors.onSurface,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val shape = MaterialShapes.Cookie12Sided.toShape()
                if (profile.isLoggedIn) {
                    ArtworkImage(
                        model = profile.avatarUrl,
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                        shape = shape,
                        fallbackIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    )
                } else {
                    Surface(shape = shape, color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer, modifier = Modifier.size(72.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(32.dp)) }
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (profile.isLoggedIn) profile.username else "Last.fm",
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (profile.isLoggedIn) {
                            "${NumberFormat.getIntegerInstance().format(profile.totalScrobbles)} scrobbles · ${profile.scrobblesToday} today"
                        } else {
                            "Connect to scrobble, sync loves and bring your listening into Home."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (profile.isLoggedIn) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            haptic.quickClick()
                            val url = "https://www.last.fm/user/" + URLEncoder.encode(profile.username, Charsets.UTF_8.name()).replace("+", "%20")
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        },
                        modifier = Modifier.weight(1f),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Profile")
                    }
                    OutlinedButton(
                        onClick = {
                            haptic.quickClick()
                            onSignOut()
                        },
                        modifier = Modifier.weight(1f),
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Log out")
                    }
                }
            } else {
                val height = ButtonDefaults.MediumContainerHeight
                Button(
                    onClick = {
                        haptic.quickClick()
                        onConnect()
                    },
                    modifier = Modifier.fillMaxWidth().height(height),
                    shapes = ButtonDefaults.shapesFor(height),
                ) { Text("Connect Last.fm", style = ButtonDefaults.textStyleFor(height)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignOutSheet(onSignOut: () -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    LaunchedEffect(Unit) { haptic.sectionOpen() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SheetHeader(
                icon = Icons.AutoMirrored.Rounded.Logout,
                title = "Log out of Last.fm?",
                body = "Inami stops sending your plays and forgets your profile on this phone. Your Last.fm account stays as it is.",
            )
            SheetButtons(
                confirm = "Log out",
                decline = "Stay",
                enabled = true,
                busy = false,
                onConfirm = {
                    haptic.quickClick()
                    onSignOut()
                },
                onDecline = {
                    haptic.quickClick()
                    onDismiss()
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LastFmSurfacesCard(
    enabled: Boolean,
    connected: Boolean,
    preferences: LastFmPreferences,
    onEnabledChange: (Boolean) -> Unit,
    onToggle: (LastFmSurface, Boolean) -> Unit,
) {
    val haptic = LocalHapticController.current
    val chipsEnabled = enabled && connected
    val shape = MaterialTheme.shapes.extraLarge
    Surface(
        modifier = Modifier.fillMaxWidth().then(searchTargetModifier(LASTFM_DATA_TITLE, shape, onCard = true)),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(LASTFM_DATA_TITLE, style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        if (enabled) "Shown in the places picked below." else "Inami only uses this device's plays.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                InamiSwitch(checked = enabled, onCheckedChange = {
                    haptic.toggleSwitch()
                    onEnabledChange(it)
                })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LastFmSurface.entries.forEach { surface ->
                    val shown = preferences.shows(surface)
                    FilterChip(
                        selected = shown && chipsEnabled,
                        enabled = chipsEnabled,
                        onClick = {
                            haptic.quickClick()
                            onToggle(surface, !shown)
                        },
                        label = { Text(surface.chipLabel()) },
                        leadingIcon = if (shown && chipsEnabled) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                        } else {
                            null
                        },
                    )
                }
            }
            if (!connected) {
                Text("Connect Last.fm to choose where its data shows up.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun LastFmSurface.chipLabel(): String = when (this) {
    LastFmSurface.HOME_FEED -> "Home feed"
    else -> label
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScrobbleMasterSwitch(enabled: Boolean, connected: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val container by animateColorAsState(
        if (enabled) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        motion.effects(),
        label = "scrobbleMaster",
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .settingsRole(SettingsItemRole.PLAIN)
            .then(searchTargetModifier(SCROBBLE_TITLE, MaterialTheme.shapes.extraLarge, onCard = true))
            .semantics { role = Role.Switch },
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        onClick = {
            haptic.toggleSwitch()
            onChange(!enabled)
        },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(SCROBBLE_TITLE, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    text = when {
                        !connected -> "Plays are saved and sent once you connect Last.fm."
                        enabled -> "Plays are sent to Last.fm using the rules below."
                        else -> "Nothing is sent to Last.fm."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            InamiSwitch(checked = enabled, onCheckedChange = null)
        }
    }
}
