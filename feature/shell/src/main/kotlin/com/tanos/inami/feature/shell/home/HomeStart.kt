package com.tanos.inami.feature.shell.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.data.ScanState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.player.ambience.AmbienceViewModel
import com.tanos.inami.feature.player.ambience.RelaxingSoundsRow
import com.tanos.inami.feature.shell.AudioAccess
import com.tanos.inami.feature.shell.rememberAudioAccess
import com.tanos.inami.feature.shell.settings.songinfo.grouped
import com.tanos.inami.feature.shell.setup.rememberIsCar
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

/** Home without a single song: every way to get something to play, most likely first. */
@Composable
internal fun HomeStart(
    onSearchOnline: () -> Unit,
    onChooseSources: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeStartViewModel = hiltViewModel(),
    ambience: AmbienceViewModel = hiltViewModel(),
) {
    if (LocalBackendUiPolicy.current.remote) {
        InamiEmptyState(
            message = "Nothing to play over there yet",
            hint = "Songs on the other device show up here.",
            compact = true,
            modifier = modifier,
        )
        return
    }
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val scan by viewModel.scan.collectAsStateWithLifecycle()
    val hasOnlineSource by viewModel.hasOnlineSource.collectAsStateWithLifecycle()
    val folderFailed by viewModel.folderFailed.collectAsStateWithLifecycle()
    val sounds by ambience.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val access = rememberAudioAccess(viewModel::onAccessAllowed)
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            haptic.successPulse()
            viewModel.addFolder(uri)
        }
    }
    val canFindOnline = LocalProviders.current.supports(ProviderCapability.SEARCH)
    val inCar = rememberIsCar()
    val options = remember(goals, access.allowed, canFindOnline, inCar) {
        homeStartOptions(goals, access.allowed, canFindOnline, inCar)
    }
    var soundsOpen by rememberSaveable { mutableStateOf(false) }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        HomeStartStatus(scan, access.allowed, folderFailed, inCar)
        Column(
            modifier = Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth().padding(top = 24.dp),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            options.forEachIndexed { index, option ->
                HomeStartRow(
                    text = option.text(access, inCar),
                    index = index,
                    count = options.size,
                    onClick = {
                        haptic.quickClick()
                        when (option) {
                            HomeStartOption.ALLOW_ACCESS -> access.ask()
                            HomeStartOption.CHOOSE_FOLDER -> folderPicker.launch(null)
                            HomeStartOption.FIND_ONLINE -> if (hasOnlineSource) onSearchOnline() else onChooseSources()
                            HomeStartOption.RELAX -> {
                                soundsOpen = true
                                if (!sounds.isOn) ambience.play()
                            }
                        }
                    },
                )
            }
        }
        AnimatedVisibility(
            visible = soundsOpen || sounds.isOn,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            RelaxingSoundsRow(
                modifier = Modifier.padding(top = 20.dp),
                contentPadding = PaddingValues(horizontal = 4.dp),
                viewModel = ambience,
            )
        }
        if (access.allowed && scan !is ScanState.Scanning) {
            TextButton(
                onClick = {
                    haptic.quickClick()
                    viewModel.rescan()
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.padding(top = 8.dp),
            ) { Text("Scan again") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeStartStatus(scan: ScanState, allowed: Boolean, folderFailed: Boolean, inCar: Boolean) {
    val motion = InamiMotion.current
    val scanning = scan is ScanState.Scanning
    Column(
        modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedContent(
            targetState = scanning,
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            contentAlignment = Alignment.Center,
            label = "homeStartHero",
        ) { working ->
            Box(
                Modifier.size(HeroSize).background(MaterialTheme.colorScheme.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                if (working) {
                    LoadingIndicator(color = MaterialTheme.colorScheme.onSecondaryContainer)
                } else {
                    Icon(
                        Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(HeroSize * 0.42f),
                    )
                }
            }
        }
        Text(
            if (scanning) "Reading your music" else "What would you like to hear?",
            style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        homeStartDetail(scan, allowed, folderFailed, inCar)?.let { detail ->
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = if (folderFailed || scan is ScanState.Error) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

internal fun homeStartDetail(scan: ScanState, allowed: Boolean, folderFailed: Boolean, inCar: Boolean = false): String? = when {
    scan is ScanState.Scanning -> if (scan.total > 0) "${scan.scanned.grouped()} of ${scan.total.grouped()} songs" else null
    folderFailed -> "That folder couldn't be opened. Choose it again or pick another one."
    scan is ScanState.Error -> "Your music couldn't be read. Try scanning again."
    allowed -> if (inCar) "There are no songs in this car yet." else "There are no songs on this phone yet."
    else -> null
}

private class StartText(val icon: ImageVector, val title: String, val detail: String)

private fun HomeStartOption.text(access: AudioAccess, inCar: Boolean): StartText = when (this) {
    HomeStartOption.ALLOW_ACCESS -> StartText(
        Icons.Rounded.LibraryMusic,
        "Allow access to your music",
        if (access.declined) {
            "You declined before, so this opens Android's settings. Turn on “Music and audio” there."
        } else {
            "Android needs your OK before Inami can find the songs ${if (inCar) "in this car" else "on this phone"}."
        },
    )
    HomeStartOption.CHOOSE_FOLDER -> StartText(
        Icons.Rounded.CreateNewFolder,
        "Choose a music folder",
        if (access.allowed) "Also on a memory card or USB stick." else "Inami only sees the folder you pick.",
    )
    HomeStartOption.FIND_ONLINE -> StartText(
        Icons.Rounded.TravelExplore,
        "Find music online",
        "Search and stream songs you don't have.",
    )
    HomeStartOption.RELAX -> StartText(
        Icons.Rounded.Waves,
        "Play relaxing sounds",
        "Rain, ocean, streams and noise. No music needed.",
    )
}

@Composable
private fun HomeStartRow(text: StartText, index: Int, count: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val first = index == 0
    SegmentedListItem(
        index = index,
        count = count,
        onClick = onClick,
        containerColor = if (first) colors.primaryContainer else colors.surfaceContainer,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(if (first) colors.primary else colors.secondaryContainer, cardShapes.medium),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                text.icon,
                contentDescription = null,
                tint = if (first) colors.onPrimary else colors.onSecondaryContainer,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = if (first) colors.onPrimaryContainer else colors.onSurface,
            )
            Text(
                text.detail,
                style = MaterialTheme.typography.bodyMedium,
                color = if (first) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = if (first) colors.onPrimaryContainer else colors.onSurfaceVariant,
        )
    }
}

private val HeroSize = 96.dp
private val ContentMaxWidth = 560.dp
