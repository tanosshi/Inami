package com.tanos.inami.feature.shell.setup

import androidx.compose.ui.res.stringResource
import com.tanos.inami.feature.shell.R
import com.tanos.inami.provider.ui.LocalProviders
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import java.time.LocalTime
import kotlinx.coroutines.delay

private val welcomeSatellites = listOf(
    OrbitSatellite(Icons.Rounded.Lyrics, MaterialShapes.Cookie6Sided),
    OrbitSatellite(Icons.Rounded.Equalizer, MaterialShapes.Pill),
    OrbitSatellite(Icons.Rounded.Headphones, MaterialShapes.Clover4Leaf),
    OrbitSatellite(Icons.Rounded.TravelExplore, MaterialShapes.Gem),
)

private val localWelcomeSatellites = listOf(
    OrbitSatellite(Icons.Rounded.Lyrics, MaterialShapes.Cookie6Sided),
    OrbitSatellite(Icons.Rounded.Equalizer, MaterialShapes.Pill),
    OrbitSatellite(Icons.Rounded.Headphones, MaterialShapes.Clover4Leaf),
    OrbitSatellite(Icons.Rounded.LibraryMusic, MaterialShapes.Gem),
)

@Composable
internal fun SetupWelcomePage(modifier: Modifier = Modifier) {
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            in 18..22 -> "Good evening"
            else -> "Hello, night owl"
        }
    }
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val compact = maxHeight < 600.dp
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .widthIn(max = SetupContentMaxWidth)
                .fillMaxWidth()
                .setupScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val heroSize = if (compact) HeroMainSizeCompact else HeroMainSize
            SetupOrbitHero(
                mainShape = MaterialShapes.Cookie12Sided,
                mainSize = heroSize,
                satellites = if (LocalProviders.current.hasProviders) welcomeSatellites else localWelcomeSatellites,
            ) {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(heroSize * 0.42f),
                )
            }
            Spacer(Modifier.height(if (compact) 12.dp else 28.dp))
            StaggeredReveal(order = 0) {
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            StaggeredReveal(order = 1) {
                Text(
                    text = stringResource(R.string.setup_welcome_to_inami),
                    style = if (compact) MaterialTheme.typography.displaySmallEmphasized else MaterialTheme.typography.displayMediumEmphasized,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(8.dp))
            StaggeredReveal(order = 2) {
                Text(
                    text = if (LocalProviders.current.hasProviders) {
                        stringResource(R.string.setup_your_music_your_way_lets_get_you)
                    } else {
                        stringResource(R.string.setup_the_music_on_your_phone_played)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Slides and fades its content up after a short delay picked by [order]. */
@Composable
internal fun StaggeredReveal(order: Int, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    val progress = remember { Animatable(if (motion.enabled) 0f else 1f) }
    LaunchedEffect(Unit) {
        delay(140L + order * 90L)
        progress.animateTo(1f, motion.spatial())
    }
    Box(
        Modifier.graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            translationY = (1f - progress.value) * 24.dp.toPx()
        },
    ) { content() }
}
