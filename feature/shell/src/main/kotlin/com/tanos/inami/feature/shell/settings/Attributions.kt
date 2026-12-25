package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.ImageCreditsRepository
import com.tanos.inami.data.WikimediaCredit
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal object CreditLinks {
    const val SPONSORBLOCK = "https://sponsor.ajay.app"
    const val SPONSORBLOCK_LICENSE = "https://creativecommons.org/licenses/by-nc-sa/4.0/"
}

internal sealed interface ImageCreditsState {
    data object Loading : ImageCreditsState
    data class Loaded(val credits: List<WikimediaCredit>) : ImageCreditsState
    data class Failed(val message: String) : ImageCreditsState
}

@HiltViewModel
class ImageCreditsViewModel @Inject constructor(
    private val repository: ImageCreditsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<ImageCreditsState>(ImageCreditsState.Loading)
    internal val state: StateFlow<ImageCreditsState> = _state.asStateFlow()
    private var loadJob: Job? = null

    /** Reloads only when nothing is loaded yet, so reopening the sheet shows the last list at once. */
    fun load(force: Boolean = false) {
        if (loadJob?.isActive == true) return
        if (!force && _state.value is ImageCreditsState.Loaded) return
        _state.value = ImageCreditsState.Loading
        loadJob = viewModelScope.launch {
            _state.value = repository.wikimediaCredits().fold(
                onSuccess = { ImageCreditsState.Loaded(it) },
                onFailure = { ImageCreditsState.Failed(it.toUserMessage("Couldn't reach Wikimedia Commons.")) },
            )
        }
    }
}

/** Credit line for data whose licence asks for attribution where it is used, with a link to the source. */
@Composable
internal fun AttributionNote(text: String, linkLabel: String, url: String) {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN).fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = { haptic.quickClick(); uriHandler.openSafely(url) },
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) { Text(linkLabel) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WikimediaCreditsSheet(
    onDismiss: () -> Unit,
    viewModel: ImageCreditsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    LaunchedEffect(viewModel) { viewModel.load() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Text(stringResource(R.string.settings_artist_photo_credits), style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                stringResource(R.string.settings_photos_from_wikimedia_commons_each_under),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
        }
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "imageCredits",
        ) { current ->
            when (current) {
                ImageCreditsState.Loading -> CreditsMessage(icon = null, title = stringResource(R.string.settings_looking_up_authors), body = null)
                is ImageCreditsState.Failed -> CreditsMessage(
                    icon = Icons.Rounded.ErrorOutline,
                    title = stringResource(R.string.settings_couldnt_load_the_credits),
                    body = current.message,
                    action = "Try again" to { viewModel.load(force = true) },
                )
                is ImageCreditsState.Loaded -> if (current.credits.isEmpty()) {
                    CreditsMessage(
                        icon = Icons.Rounded.PhotoLibrary,
                        title = stringResource(R.string.settings_no_wikimedia_photos_yet),
                        body = stringResource(R.string.settings_artist_photos_found_on_wikimedia_commons),
                    )
                } else {
                    CreditsList(current.credits)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CreditsMessage(
    icon: ImageVector?,
    title: String,
    body: String?,
    action: Pair<String, () -> Unit>? = null,
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        if (icon == null) {
            LoadingIndicator(Modifier.size(56.dp))
        } else {
            val shape = MaterialShapes.Cookie9Sided.toShape()
            Box(
                Modifier.size(64.dp).background(MaterialTheme.colorScheme.secondaryContainer, shape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        body?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        action?.let { (label, onClick) ->
            Button(onClick = { haptic.quickClick(); onClick() }, shapes = ButtonDefaults.shapes()) { Text(label) }
        }
    }
}

private val CreditOuterCorner = 28.dp
private val CreditInnerCorner = 6.dp

@Composable
private fun CreditsList(credits: List<WikimediaCredit>) {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        itemsIndexed(credits, key = { _, credit -> credit.fileName }) { index, credit ->
            val top = if (index == 0) CreditOuterCorner else CreditInnerCorner
            val bottom = if (index == credits.lastIndex) CreditOuterCorner else CreditInnerCorner
            Surface(
                onClick = { haptic.quickClick(); uriHandler.openSafely(credit.filePageUrl) },
                shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    SettingsIconTile(
                        Icons.Rounded.Photo,
                        MaterialTheme.colorScheme.tertiaryContainer,
                        MaterialTheme.colorScheme.onTertiaryContainer,
                        size = 40.dp,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(credit.artist ?: credit.fileName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.settings_photo, credit.author ?: "author not listed"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        credit.license?.let { license ->
                            AssistChip(
                                onClick = {
                                    haptic.quickClick()
                                    uriHandler.openSafely(credit.licenseUrl ?: credit.filePageUrl)
                                },
                                label = { Text(license) },
                                shape = MaterialTheme.shapes.extraLargeIncreased,
                                colors = AssistChipDefaults.assistChipColors(
                                    labelColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = stringResource(R.string.settings_open_on_wikimedia_commons),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Opens the Wikimedia photo credits from wherever Wikimedia artist photos can be switched on. */
@Composable
internal fun WikimediaCreditsButton() {
    val haptic = LocalHapticController.current
    var show by rememberSaveable { mutableStateOf(false) }
    AssistChip(
        onClick = { haptic.quickClick(); show = true },
        label = { Text(stringResource(R.string.settings_photo_credits)) },
        leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
        shape = MaterialTheme.shapes.extraLargeIncreased,
    )
    if (show) WikimediaCreditsSheet(onDismiss = { show = false })
}

internal fun UriHandler.openSafely(url: String) {
    runCatching { openUri(url) }
}
