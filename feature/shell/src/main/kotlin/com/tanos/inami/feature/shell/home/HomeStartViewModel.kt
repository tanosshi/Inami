package com.tanos.inami.feature.shell.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.model.ScanSource
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.UserGoal
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal enum class HomeStartOption { ALLOW_ACCESS, CHOOSE_FOLDER, FIND_ONLINE, RELAX }

/** The ways out of an empty library. What someone said they want Inami for comes first. */
internal fun homeStartOptions(
    goals: Set<UserGoal>,
    audioAllowed: Boolean,
    canFindOnline: Boolean,
    inCar: Boolean = false,
): List<HomeStartOption> {
    val local = if (audioAllowed) {
        listOf(HomeStartOption.CHOOSE_FOLDER)
    } else {
        listOf(HomeStartOption.ALLOW_ACCESS, HomeStartOption.CHOOSE_FOLDER)
    }
    return listOf(
        localGoals to local,
        onlineGoals to listOf(HomeStartOption.FIND_ONLINE).filter { canFindOnline },
        setOf(UserGoal.RELAX) to listOf(HomeStartOption.RELAX).filterNot { inCar },
    ).sortedByDescending { (wanted, _) -> wanted.any(goals::contains) }.flatMap { it.second }
}

private val localGoals = setOf(UserGoal.MY_MUSIC)
private val onlineGoals = setOf(UserGoal.FIND_ONLINE, UserGoal.MOVE_IN, UserGoal.SOULSEEK)

@HiltViewModel
internal class HomeStartViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    settings: SettingsRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    val goals: StateFlow<Set<UserGoal>> = settings.observeSettings()
        .map { it.goals }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), emptySet())

    val hasOnlineSource: StateFlow<Boolean> = settings.observeSettings()
        .map { it.hasPlayableOnlineSource || it.soulseekEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), false)

    val scan: StateFlow<ScanState> = library.observeScanState()
        .catch { emit(ScanState.Idle) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), ScanState.Idle)

    private val _folderFailed = MutableStateFlow(false)
    val folderFailed: StateFlow<Boolean> = _folderFailed.asStateFlow()

    fun onAccessAllowed() = inLibrary {
        library.onAudioPermissionState(granted = true)
        library.rescan(ScanSource.MEDIA_STORE)
    }

    fun rescan() = inLibrary { library.rescan() }

    fun addFolder(treeUri: Uri) {
        _folderFailed.value = false
        appScope.launch {
            _folderFailed.value = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                library.addSafTree(treeUri.toString())
            }.isFailure
        }
    }

    /** Reading a library goes on when Home is left. */
    private fun inLibrary(work: suspend () -> Unit) {
        appScope.launch { runCatching { work() } }
    }

    private companion object {
        const val STOP_AFTER_MS = 5_000L
    }
}
