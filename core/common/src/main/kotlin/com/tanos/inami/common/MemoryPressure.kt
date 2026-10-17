package com.tanos.inami.common

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration

fun Context.onMemoryPressure(minLevel: Int = ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN, onTrim: () -> Unit) {
    applicationContext.registerComponentCallbacks(
        object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= minLevel) onTrim()
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Superseded by onTrimMemory")
            override fun onLowMemory() = onTrim()
        },
    )
}
