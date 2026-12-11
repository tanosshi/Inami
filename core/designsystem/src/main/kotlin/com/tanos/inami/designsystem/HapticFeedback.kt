package com.tanos.inami.designsystem

import androidx.compose.runtime.staticCompositionLocalOf

interface InamiHapticFeedback {
    var enabled: Boolean

    fun pillTabSwitch() = Unit
    fun accordionUnfold() = Unit
    fun dockIconMagnetism(intensity: Float = 1f) = Unit
    fun dockIconMagnetismSoft(intensity: Float = 1f) = Unit
    fun pullRefreshTension(depth: Float) = Unit
    fun pullRefreshRelease() = Unit
    fun microDialPrecision() = Unit
    fun heavyCameraShutter() = Unit
    fun raindropSplashClean() = Unit
    fun quickClick() = Unit
    fun toggleSwitch() = Unit
    fun sectionOpen() = Unit
    fun sectionClose() = Unit
    fun screenTransition() = Unit
    fun playerOpen() = Unit
    fun elasticBounce() = Unit
    fun successPulse() = Unit
    fun infiniteScrollTick() = Unit
    fun fadeIn() = Unit
    fun dropletSplash() = Unit
    fun beatTick() = Unit
}

object NoOpHapticFeedback : InamiHapticFeedback {
    override var enabled: Boolean = false
}

val LocalHapticController = staticCompositionLocalOf<InamiHapticFeedback> {
    NoOpHapticFeedback
}
