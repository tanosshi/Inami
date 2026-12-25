package com.tanos.inami.feature.widget.studio

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.withAppLanguage
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.model.AppSettings
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class WidgetStudioActivity : ComponentActivity() {
    @Inject lateinit var settingsRepository: SettingsRepository

    private val viewModel: WidgetStudioViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleConfigure(intent, firstLaunch = savedInstanceState == null)
        setContent {
            val settings by settingsRepository.observeSettings().collectAsStateWithLifecycle(initialValue = AppSettings())
            InamiTheme(settings = settings) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    StudioApp(viewModel, onFinish = ::finish)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleConfigure(intent, firstLaunch = true)
    }

    private fun handleConfigure(intent: Intent, firstLaunch: Boolean) {
        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        if (firstLaunch) viewModel.openConfigure(appWidgetId)
    }
}

/** The studio inside another screen. Without [onClose] it has no way back of its own. */
@Composable
fun WidgetStudioPane(onClose: (() -> Unit)?, viewModel: WidgetStudioViewModel = hiltViewModel()) = StudioApp(viewModel, onClose)

@Composable
private fun StudioApp(viewModel: WidgetStudioViewModel, onFinish: (() -> Unit)?) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val studio by viewModel.studio.collectAsStateWithLifecycle()
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val installed by viewModel.installed.collectAsStateWithLifecycle()
    val motion = InamiMotion.current

    BackHandler(enabled = screen == StudioScreen.Editor) { viewModel.closeEditor() }

    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            val forward = targetState == StudioScreen.Editor
            (slideInHorizontally(motion.spatial()) { width -> if (forward) width / 4 else -width / 4 } + fadeIn(motion.effects()))
                .togetherWith(slideOutHorizontally(motion.spatial()) { width -> if (forward) -width / 4 else width / 4 } + fadeOut(motion.effects()))
        },
        label = "studioScreen",
    ) { current ->
        when (current) {
            StudioScreen.Home -> StudioHomeScreen(viewModel, studio, installed, snapshot, onClose = onFinish)
            is StudioScreen.Chooser -> LayoutChooserScreen(viewModel, current.appWidgetId, studio, snapshot, onDone = { onFinish?.invoke() })
            StudioScreen.Editor -> editor?.let { state ->
                WidgetEditorScreen(viewModel, state, studio, snapshot, onBack = viewModel::closeEditor)
            }
        }
    }
}
