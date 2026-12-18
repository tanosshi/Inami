package com.tanos.inami.feature.recap

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.model.AppSettings
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class RecapActivity : ComponentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository

    private val viewModel: RecapViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val settings by settingsRepository.observeSettings().collectAsStateWithLifecycle(initialValue = null as AppSettings?)
            val loaded = settings ?: return@setContent
            InamiTheme(settings = loaded, applySystemBarIcons = false) {
                RecapRoute(viewModel = viewModel, onClose = ::finish)
            }
        }
    }

    companion object {
        const val EXTRA_YEAR = "year"

        fun intent(context: Context, year: Int? = null): Intent =
            Intent(context, RecapActivity::class.java).apply { if (year != null) putExtra(EXTRA_YEAR, year) }
    }
}
