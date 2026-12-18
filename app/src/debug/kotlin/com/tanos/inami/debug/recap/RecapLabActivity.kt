package com.tanos.inami.debug.recap

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tanos.inami.data.metadata.ArtworkColorRepository
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.feature.recap.RecapActivity
import com.tanos.inami.feature.recap.RecapRoute
import com.tanos.inami.feature.recap.RecapSeasonCard
import com.tanos.inami.feature.recap.RecapSeenStore
import com.tanos.inami.feature.recap.RecapTeaser
import com.tanos.inami.feature.recap.RecapYearsEntry
import com.tanos.inami.feature.recap.RecapViewModel
import com.tanos.inami.model.AppSettings
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Debug-only recap lab, declared in the debug manifest so release builds never contain it.
 * Boot straight into a profile with:
 * `adb shell am start -S -n <package>/com.tanos.inami.debug.recap.RecapLabActivity --es profile FULL [--ei year 2025]`
 */
@AndroidEntryPoint
class RecapLabActivity : ComponentActivity() {

    @Inject lateinit var artworkColors: ArtworkColorRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val bootProfile = intent.getStringExtra(EXTRA_PROFILE)?.let { name -> LabProfile.entries.firstOrNull { it.name == name } }
        val bootYear = intent.getIntExtra(RecapActivity.EXTRA_YEAR, 0).takeIf { it > 0 }
        setContent {
            InamiTheme(settings = AppSettings(), applySystemBarIcons = false) {
                var profile by rememberSaveable { mutableStateOf(bootProfile) }
                var run by rememberSaveable { mutableIntStateOf(0) }
                val current = profile
                if (current == null) {
                    ProfileList(onPick = {
                        run++
                        profile = it
                    })
                } else {
                    BackHandler { profile = null }
                    LabRecap(current, run, bootYear.takeIf { current == bootProfile }, artworkColors, onClose = { profile = null })
                }
            }
        }
    }

    companion object {
        const val EXTRA_PROFILE = "profile"
        const val SEEN_PREFS = "recap_lab"
    }
}

@Composable
private fun LabRecap(profile: LabProfile, run: Int, year: Int?, colors: ArtworkColorRepository, onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val repository = remember(profile, run) { LabRecapRepository(context, profile) }
    DisposableEffect(repository) { onDispose { repository.close() } }
    val viewModel: RecapViewModel = viewModel(
        key = "recap-lab-${profile.name}-$run",
        factory = viewModelFactory {
            initializer {
                RecapViewModel(
                    repository = repository,
                    colors = colors,
                    seenStore = RecapSeenStore(context, RecapLabActivity.SEEN_PREFS),
                    savedStateHandle = SavedStateHandle(mapOf(RecapActivity.EXTRA_YEAR to (year ?: 0))),
                )
            }
        },
    )
    RecapRoute(viewModel = viewModel, onClose = onClose)
}

@Composable
private fun ProfileList(onPick: (LabProfile) -> Unit) {
    val context = LocalContext.current
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        LazyColumn(
            Modifier.fillMaxSize().safeDrawingPadding(),
            contentPadding = PaddingValues(vertical = 16.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Text("Recap lab", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium))
                    Text(
                        "Mock data in an in-memory database. Your library, history and telemetry are not touched.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { clearSeen(context) }) { Text("Forget watched years") }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Entry points, as Home and Most played show them",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    RecapSeasonCard(
                        teaser = RecapTeaser(year = 2026, msPlayed = 212 * 3_600_000L, plays = 2_789, topArtist = "Harbor Lights"),
                        onOpen = { onPick(LabProfile.FULL) },
                    )
                    RecapYearsEntry(years = listOf(2026, 2025), onOpen = { onPick(LabProfile.FULL) })
                }
            }
            items(LabProfile.entries) { profile ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(profile) }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(profile.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text(profile.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun clearSeen(context: Context) {
    context.getSharedPreferences(RecapLabActivity.SEEN_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
}
