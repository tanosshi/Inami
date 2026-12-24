package com.tanos.inami.feature.player.ambience

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.ambience.AmbienceIntents
import com.tanos.inami.common.withAppLanguage
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.model.AppSettings
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class AmbienceQuickActivity : ComponentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository

    private val viewModel: AmbienceViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleStart(intent)
        setContent {
            val settings by settingsRepository.observeSettings().collectAsStateWithLifecycle(initialValue = null as AppSettings?)
            val loaded = settings ?: return@setContent
            InamiTheme(settings = loaded) {
                AmbienceSheet(
                    onDismiss = ::finish,
                    onOpenSettings = {
                        startActivity(AmbienceIntents.openAmbienceIntent(this))
                        finish()
                    },
                    viewModel = viewModel,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleStart(intent)
    }

    // The tile lands here when Android refused a background start, and launcher shortcuts land here with a sound.
    private fun handleStart(intent: Intent) {
        if (intent.getBooleanExtra(AmbienceIntents.EXTRA_START_PLAYING, false)) viewModel.play(AmbienceIntents.soundOf(intent))
    }
}
