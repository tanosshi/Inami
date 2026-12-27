package com.tanos.inami.feature.shell.settings.about

import android.content.ClipData
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dataset
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.LastFmLinks
import com.tanos.inami.common.diagnostics.TestersBuild
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.BuildConfig
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.news.WhatsNewSheet
import com.tanos.inami.feature.shell.settings.CreditLinks
import com.tanos.inami.feature.shell.settings.DataSourcesSheet
import com.tanos.inami.feature.shell.settings.OpenSourceLicencesSheet
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.WikimediaCreditsSheet
import com.tanos.inami.feature.shell.settings.openSafely
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.update.UpdateInstall
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AboutSheet { NOTES, DATA_SOURCES, PHOTOS, LICENCES }

@Composable
internal fun AboutSettings(
    onOpenCategory: (SettingsCategory, String?) -> Unit = { _, _ -> },
    viewModel: AboutViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val install by viewModel.install.collectAsStateWithLifecycle()
    val providers = LocalProviders.current
    val open = LocalUriHandler.current::openSafely
    var sheet by rememberSaveable { mutableStateOf<AboutSheet?>(null) }

    AboutPage(
        state = state,
        install = install,
        updatesFromHere = providers.channel == DistributionChannel.FULL,
        youTube = providers.has(ProviderIds.YOUTUBE),
        onCheck = viewModel::checkForUpdates,
        onChecksByItself = viewModel::setChecksByItself,
        onInstall = { update -> if (!viewModel.install(update)) open(update.releaseUrl) },
        onCancelInstall = viewModel::cancelInstall,
        onOpenLink = open,
        onNotes = { sheet = AboutSheet.NOTES },
        onDataSources = { sheet = AboutSheet.DATA_SOURCES },
        onPhotos = { sheet = AboutSheet.PHOTOS },
        onLicences = { sheet = AboutSheet.LICENCES },
    )

    val close = { sheet = null }
    when (sheet) {
        AboutSheet.NOTES -> if (state.notes.isNotEmpty()) {
            WhatsNewSheet(
                notes = state.notes,
                onOpenPlace = { place -> close(); onOpenCategory(place.category, place.settingId) },
                onDismiss = close,
            )
        }
        AboutSheet.DATA_SOURCES -> DataSourcesSheet(onDismiss = close)
        AboutSheet.PHOTOS -> WikimediaCreditsSheet(onDismiss = close)
        AboutSheet.LICENCES -> OpenSourceLicencesSheet(onDismiss = close)
        null -> Unit
    }
}

@Composable
internal fun AboutPage(
    state: AboutUiState,
    install: UpdateInstall,
    updatesFromHere: Boolean,
    youTube: Boolean,
    onCheck: () -> Unit,
    onChecksByItself: (Boolean) -> Unit,
    onInstall: (AppUpdateCheck.Available) -> Unit,
    onCancelInstall: () -> Unit,
    onOpenLink: (String) -> Unit,
    onNotes: () -> Unit,
    onDataSources: () -> Unit,
    onPhotos: () -> Unit,
    onLicences: () -> Unit,
) {
    SettingsPlainItem {
        AboutHero(
            UpdateOffer(
                status = state.update,
                install = install,
                checksByItself = state.checksByItself,
                onCheck = onCheck,
                onGet = onInstall,
                onCancel = onCancelInstall,
                onOpenRelease = { onOpenLink(it.releaseUrl) },
            ).takeIf { updatesFromHere },
        )
    }
    if (updatesFromHere) {
        SwitchRow(
            title = stringResource(R.string.settings_look_for_updates_by_itself),
            subtitle = stringResource(R.string.settings_asks_github_once_a_day_nothing_about),
            checked = state.checksByItself,
            onCheckedChange = onChecksByItself,
            icon = Icons.Rounded.Update,
        )
    }
    if (state.notes.isNotEmpty()) {
        SettingsNavigationRow(
            icon = Icons.Rounded.NewReleases,
            title = stringResource(R.string.shell_whats_new),
            subtitle = stringResource(R.string.settings_what_changed_in_and_earlier_versions, state.notes.first().version),
            onClick = onNotes,
        )
    }
    VersionDetailsRow(state.driver)

    SettingsSubheader(stringResource(R.string.settings_open_source))
    SettingsPlainItem { OpenSourceTiles(onOpenLink) }

    SettingsSubheader(stringResource(R.string.about_credits))
    if (state.lastFmEnabled) {
        SettingsNavigationRow(
            icon = Icons.Rounded.GraphicEq,
            title = stringResource(R.string.shell_last_fm),
            subtitle = stringResource(R.string.settings_powered_by_audioscrobbler_scrobbles),
            onClick = { onOpenLink(LastFmLinks.HOME) },
            trailing = { OpensInBrowser() },
        )
    }
    if (youTube) {
        SettingsNavigationRow(
            icon = Icons.Rounded.FastForward,
            title = stringResource(R.string.settings_sponsorblock),
            subtitle = stringResource(R.string.settings_skip_segments_by_sponsorblock),
            onClick = { onOpenLink(CreditLinks.SPONSORBLOCK) },
            trailing = { OpensInBrowser() },
        )
    }
    SettingsNavigationRow(
        icon = Icons.Rounded.Dataset,
        title = stringResource(R.string.settings_data_sources),
        subtitle = stringResource(R.string.settings_musicbrainz_cover_art_archive_lrclib_and),
        onClick = onDataSources,
    )
    SettingsNavigationRow(
        icon = Icons.Rounded.PhotoLibrary,
        title = stringResource(R.string.settings_artist_photos),
        subtitle = stringResource(R.string.settings_authors_and_licences_of_the_wikimedia),
        onClick = onPhotos,
    )
    SettingsNavigationRow(
        icon = Icons.Rounded.Description,
        title = stringResource(R.string.settings_open_source_licences),
        subtitle = stringResource(R.string.settings_every_library_in_this_build_and_its),
        onClick = onLicences,
    )

    SettingsSubheader(stringResource(R.string.settings_privacy))
    SettingsNavigationRow(
        icon = Icons.Rounded.PrivacyTip,
        title = stringResource(R.string.settings_privacy_policy),
        subtitle = stringResource(R.string.settings_what_leaves_your_phone_to_whom_and),
        onClick = { onOpenLink(InamiConstants.PRIVACY_POLICY_URL) },
        trailing = { OpensInBrowser() },
    )
}

/** What a bug report asks for, copied with one tap. */
@Composable
private fun VersionDetailsRow(driver: DriverVersionState) {
    val haptic = LocalHapticController.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val motion = InamiMotion.current
    val build = stringResource(
        when {
            BuildConfig.DEBUG -> R.string.settings_debug
            TestersBuild.enabled -> R.string.settings_testers
            else -> R.string.settings_release
        },
    )
    val driverText = when (driver) {
        DriverVersionState.Loading -> stringResource(R.string.about_driver_reading)
        is DriverVersionState.Loaded -> stringResource(R.string.about_driver, driver.release)
        DriverVersionState.Unavailable -> stringResource(R.string.about_no_driver)
    }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_SHOWN_MS)
            copied = false
        }
    }
    SettingsNavigationRow(
        icon = Icons.Rounded.Info,
        title = stringResource(R.string.about_details),
        subtitle = if (copied) stringResource(R.string.settings_copied) else stringResource(R.string.about_details_line, build, driverText),
        onClick = {
            haptic.successPulse()
            copied = true
            val details = buildString {
                append("Inami ${InamiConstants.APP_VERSION} ($build)")
                (driver as? DriverVersionState.Loaded)?.let { append(", DAC driver ${it.version}") }
                append(", Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
            }
            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Inami version", details))) }
        },
        trailing = {
            AnimatedContent(
                targetState = copied,
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f)) togetherWith fadeOut(motion.fastEffects())
                },
                label = "versionCopied",
            ) { done ->
                Icon(
                    if (done) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = if (done) null else stringResource(R.string.about_copy),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun OpensInBrowser() {
    Icon(
        Icons.AutoMirrored.Rounded.OpenInNew,
        contentDescription = stringResource(R.string.settings_opens_in_browser),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private const val COPIED_SHOWN_MS = 1_500L
