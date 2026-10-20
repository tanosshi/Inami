package com.tanos.inami.data.internal

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.LauncherAliases
import com.tanos.inami.model.LauncherIcon
import com.tanos.inami.model.LauncherName
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@Singleton
internal class LauncherAliasSwitcher @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    // The target is enabled before the others are disabled so the app never has zero launcher entries.
    suspend fun apply(icon: LauncherIcon, name: LauncherName) = withContext(ioDispatcher) {
        val target = LauncherAliases.className(icon, name)
        val packageManager = context.packageManager
        runCatching {
            packageManager.setState(target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            LauncherAliases.all.filter { it != target }.forEach {
                packageManager.setState(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
            }
        }.onFailure { Log.w(TAG, "Launcher alias switch to $target failed", it) }
    }

    private fun PackageManager.setState(className: String, state: Int) {
        val component = ComponentName(context.packageName, className)
        if (getComponentEnabledSetting(component) != state) {
            setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
        }
    }

    private companion object {
        const val TAG = "LauncherAlias"
    }
}
