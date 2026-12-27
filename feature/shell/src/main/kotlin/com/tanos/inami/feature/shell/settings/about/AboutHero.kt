package com.tanos.inami.feature.shell.settings.about

import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.update.UpdateInstall
import com.tanos.inami.data.update.isBusy
import com.tanos.inami.data.update.of
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.news.UpdateInstallStatus
import com.tanos.inami.feature.shell.settings.searchTargetModifier

private val ShapeSize = 176.dp
private val ShapeBleed = 28.dp
private const val STACK_FROM_FONT_SCALE = 1.2f
private const val QUARTER_TURN = 90f

/** What the update part of the hero offers; null in builds that a store updates. */
internal data class UpdateOffer(
    val status: UpdateStatus,
    val install: UpdateInstall,
    val checksByItself: Boolean,
    val onCheck: () -> Unit,
    val onGet: (AppUpdateCheck.Available) -> Unit,
    val onCancel: () -> Unit,
    val onOpenRelease: (AppUpdateCheck.Available) -> Unit,
)

/** The name, the version and whether it is the newest one. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AboutHero(update: UpdateOffer?) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val available = (update?.status as? UpdateStatus.Done)?.result as? AppUpdateCheck.Available
    val container by animateColorAsState(
        if (available != null) colors.tertiaryContainer else colors.primaryContainer,
        motion.effects(),
        label = "aboutHero",
    )
    val content by animateColorAsState(
        if (available != null) colors.onTertiaryContainer else colors.onPrimaryContainer,
        motion.effects(),
        label = "aboutHeroText",
    )
    // Larger text goes under the shape instead of running into it.
    val stacked = LocalDensity.current.fontScale > STACK_FROM_FONT_SCALE
    val shape = cardShapes.extraLargeIncreased
    Surface(
        shape = shape,
        color = container,
        contentColor = content,
        modifier = Modifier
            .fillMaxWidth()
            .then(searchTargetModifier(stringResource(R.string.settings_check_for_updates), shape, onCard = true)),
    ) {
        Box {
            NameShape(newer = available != null, Modifier.align(Alignment.TopEnd).offset(x = ShapeBleed, y = -ShapeBleed))
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp, top = if (stacked) ShapeSize - ShapeBleed + 8.dp else 72.dp),
            ) {
                Text(
                    stringResource(R.string.shell_inami),
                    style = MaterialTheme.typography.displayLargeEmphasized,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.about_version, InamiConstants.APP_VERSION),
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (update != null) UpdatePart(update, available)
            }
        }
    }
}

/** Turns and changes its form with every tap, and by itself when there is something new. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NameShape(newer: Boolean, modifier: Modifier) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    var taps by rememberSaveable { mutableIntStateOf(0) }
    MorphingShapeBadge(
        from = MaterialShapes.Cookie12Sided,
        to = MaterialShapes.SoftBurst,
        morphed = newer != (taps % 2 == 1),
        rotation = taps * QUARTER_TURN,
        color = if (newer) colors.tertiary else colors.primary,
        modifier = modifier
            .size(ShapeSize)
            .clearAndSetSemantics {}
            .clickable(remember { MutableInteractionSource() }, indication = null) {
                haptic.quickClick()
                taps++
            },
    ) {
        Icon(
            painterResource(com.tanos.inami.common.R.drawable.ic_notification_app),
            contentDescription = null,
            tint = if (newer) colors.onTertiary else colors.onPrimary,
            modifier = Modifier.size(72.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdatePart(update: UpdateOffer, available: AppUpdateCheck.Available?) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val status = update.status
    val opened = remember { status }
    LaunchedEffect(status) {
        if (status === opened) return@LaunchedEffect
        when (status) {
            is UpdateStatus.Done -> haptic.successPulse()
            is UpdateStatus.Failed -> haptic.elasticBounce()
            UpdateStatus.Idle, UpdateStatus.Checking -> Unit
        }
    }
    AnimatedContent(
        targetState = status,
        contentKey = { it::class },
        transitionSpec = {
            (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.94f)) togetherWith fadeOut(motion.fastEffects())
        },
        label = "updateStatus",
        modifier = Modifier.padding(top = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
    ) { shown -> StatusLine(shown, update.checksByItself) }
    val install = available?.let { update.install.of(it.version) } ?: UpdateInstall.Idle
    UpdateInstallStatus(install, Modifier.padding(top = 16.dp), color = if (available != null) colors.tertiary else colors.primary)
    if (install.isBusy) {
        HeroButton(
            label = stringResource(R.string.shell_cancel),
            primary = false,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            onClick = update.onCancel,
        )
        return
    }
    val get = when {
        install is UpdateInstall.Ready -> stringResource(R.string.news_install)
        install is UpdateInstall.Failed -> stringResource(R.string.shell_try_again)
        available?.file != null -> stringResource(R.string.shell_get, available.version)
        available != null -> stringResource(R.string.settings_open_github)
        else -> null
    }
    HeroButton(
        label = get ?: stringResource(
            when (status) {
                is UpdateStatus.Failed -> R.string.shell_try_again
                is UpdateStatus.Done -> R.string.shell_check_again
                UpdateStatus.Idle, UpdateStatus.Checking -> R.string.settings_check_for_updates
            },
        ),
        primary = true,
        enabled = status != UpdateStatus.Checking,
        container = if (available != null) colors.tertiary else colors.primary,
        content = if (available != null) colors.onTertiary else colors.onPrimary,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        onClick = { if (available != null) update.onGet(available) else update.onCheck() },
    )
    if (available != null && install is UpdateInstall.Failed) {
        TextButton(
            onClick = { haptic.quickClick(); update.onOpenRelease(available) },
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.news_open_on_github)) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatusLine(status: UpdateStatus, checksByItself: Boolean) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (status == UpdateStatus.Checking) LoadingIndicator(Modifier.size(48.dp))
        Column {
            val title: String
            val detail: String?
            when (status) {
                UpdateStatus.Idle -> {
                    title = stringResource(if (checksByItself) R.string.about_looks_daily else R.string.about_looks_when_asked)
                    detail = null
                }
                UpdateStatus.Checking -> {
                    title = stringResource(R.string.about_checking)
                    detail = null
                }
                is UpdateStatus.Failed -> {
                    title = stringResource(R.string.settings_couldnt_check_for_updates)
                    detail = status.message
                }
                is UpdateStatus.Done -> when (val result = status.result) {
                    is AppUpdateCheck.Available -> {
                        title = stringResource(R.string.settings_inami_is_out, result.version)
                        detail = result.file?.sizeBytes?.takeIf { it > 0 }
                            ?.let { stringResource(R.string.about_download_size, Formatter.formatShortFileSize(context, it)) }
                    }
                    is AppUpdateCheck.UpToDate -> {
                        title = stringResource(R.string.settings_youre_up_to_date)
                        detail = null
                    }
                    AppUpdateCheck.NoReleases -> {
                        title = stringResource(R.string.about_nothing_published)
                        detail = null
                    }
                }
            }
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
