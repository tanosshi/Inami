package com.tanos.inami.feature.shell.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.userMessage
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.shell.adaptive.supportsTwoPane
import com.tanos.inami.feature.shell.storage.StorageRoute
import com.tanos.inami.feature.widget.WidgetIntents
import com.tanos.inami.feature.widget.studio.WidgetStudioPane
import com.tanos.inami.model.OnlineService
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.accountUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings as one place: the directory or one page. Pages with a screen of their own open that screen instead. */
@Composable
fun SettingsRoute(
    onConnectAccount: (OnlineService) -> Unit,
    onOpenCategory: (SettingsCategory, String?) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    searchActive: Boolean = false,
    onSearchActiveChange: (Boolean) -> Unit = {},
    openLoginInitially: OnlineService? = null,
    selectedCategory: SettingsCategory? = null,
    selectedSettingId: String? = null,
    onSelectCategory: (SettingsCategory, String?) -> Unit = onOpenCategory,
    onNavigateUp: () -> Unit = {},
    allowTwoPane: Boolean = supportsTwoPane(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val userMessage by viewModel.userMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val links = LocalSettingsLinks.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticController.current
    var loginService by rememberSaveable(openLoginInitially) { mutableStateOf(openLoginInitially) }

    LaunchedEffect(Unit) { haptic.screenTransition() }
    LaunchedEffect(loginService) {
        if (loginService != null) {
            focusManager.clearFocus(force = true)
            haptic.sectionOpen()
        }
    }
    LaunchedEffect(userMessage) {
        userMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeUserMessage()
        }
    }

    val accountActions = rememberAccountActions(viewModel, onLogin = { loginService = it })
    fun opening(open: (SettingsCategory, String?) -> Unit): (SettingsCategory, String?) -> Unit = { category, settingId ->
        when (category) {
            SettingsCategory.HEAD_GESTURES -> links.headGestures(settingId)
            // Next to the directory these two fit like any other page; on a narrow screen they take all of it.
            SettingsCategory.WIDGETS ->
                if (allowTwoPane) open(category, settingId) else context.startActivity(WidgetIntents.studio(context))
            SettingsCategory.STORAGE -> if (allowTwoPane) open(category, settingId) else links.storage()
            SettingsCategory.DEVICE_CAPABILITIES -> links.deviceCapabilities()
            else -> open(category, settingId)
        }
    }

    Scaffold(modifier = modifier, snackbarHost = { SnackbarHost(snackbarHostState) }) { innerPadding ->
        CompositionLocalProvider(LocalSettingsSectionTelemetry provides viewModel::recordSectionOpened) {
            SettingsScreen(
                selectedCategory = selectedCategory,
                selectedSettingId = selectedSettingId,
                searchActive = searchActive,
                onSearchActiveChange = onSearchActiveChange,
                onOpenCategory = opening(onOpenCategory),
                onSelectCategory = opening(onSelectCategory),
                onNavigateUp = onNavigateUp,
                allowTwoPane = allowTwoPane,
                contentPadding = PaddingValues(
                    top = maxOf(innerPadding.calculateTopPadding(), contentPadding.calculateTopPadding()),
                    bottom = maxOf(innerPadding.calculateBottomPadding(), contentPadding.calculateBottomPadding()),
                ),
                onSearchAction = viewModel::runSearchAction,
                onRunSetupAgain = viewModel::runSetupAgain,
                framedPage = { category, onBack ->
                    if (category == SettingsCategory.WIDGETS) {
                        WidgetStudioPane(onClose = onBack)
                    } else {
                        StorageRoute(onNavigateUp = onBack, onOpenRecyclingBin = links.recyclingBin)
                    }
                },
            ) { category ->
                SettingsPage(
                    category = category,
                    settings = settings,
                    viewModel = viewModel,
                    accountActions = accountActions,
                    onConnectAccount = onConnectAccount,
                    onOpen = opening(onOpenCategory),
                )
            }
        }
    }

    loginService?.let { service ->
        LocalProviders.current.accountUi(service)?.AccountLoginSheet(
            onDismiss = { loginService = null },
            onLoggedIn = { session ->
                loginService = null
                viewModel.connectAccount(service, session)
            },
        )
    }
}

@Composable
private fun rememberAccountActions(
    viewModel: SettingsViewModel,
    onLogin: (OnlineService) -> Unit,
): (OnlineService) -> OnlineAccountActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cookieFileService by rememberSaveable { mutableStateOf(OnlineService.YOUTUBE_MUSIC) }
    val cookieFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: error(COOKIE_FILE_PROBLEM)
                    }
                }
                    .onSuccess { viewModel.connectAccount(cookieFileService, it) }
                    .onFailure { viewModel.notify(it.userMessage ?: COOKIE_FILE_PROBLEM) }
            }
        }
    }
    val login by rememberUpdatedState(onLogin)
    return remember(viewModel, cookieFilePicker) {
        { service ->
            OnlineAccountActions(
                onBrowserLogin = { login(service) },
                onCookieFile = {
                    cookieFileService = service
                    cookieFilePicker.launch(arrayOf("text/plain", "application/json", "*/*"))
                },
                onRefresh = { viewModel.refreshAccount(service) },
                onDisconnect = { viewModel.disconnectAccount(service) },
            )
        }
    }
}

private const val COOKIE_FILE_PROBLEM = "The selected cookies file could not be read."
