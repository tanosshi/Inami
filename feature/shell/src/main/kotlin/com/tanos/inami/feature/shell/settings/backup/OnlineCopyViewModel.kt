package com.tanos.inami.feature.shell.settings.backup

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.OnlineCopy
import com.tanos.inami.data.OnlineCopyException
import com.tanos.inami.data.OnlineCopyLifetime
import com.tanos.inami.data.OnlineCopyProblem
import com.tanos.inami.data.OnlineCopyRepository
import com.tanos.inami.data.SyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.security.SecureRandom
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface OnlineCopyStep {
    data object Loading : OnlineCopyStep
    data class Parts(val catalog: BackupCatalog) : OnlineCopyStep
    data class Lock(
        val lifetime: OnlineCopyLifetime = OnlineCopyLifetime.DAY,
        val busy: Boolean = false,
        val problem: OnlineCopyProblem? = null,
    ) : OnlineCopyStep
    data class Sent(val copy: OnlineCopy, val password: String) : OnlineCopyStep
    data class Receive(val busy: Boolean = false, val problem: OnlineCopyProblem? = null) : OnlineCopyStep

    /** Unlocked at [uri]; the restore sheet takes over from here. */
    data class Received(val uri: String) : OnlineCopyStep
}

@HiltViewModel
internal class OnlineCopyViewModel @Inject constructor(
    private val copies: OnlineCopyRepository,
    private val sync: SyncRepository,
) : ViewModel() {
    val sent: StateFlow<OnlineCopy?> = copies.sent.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _step = MutableStateFlow<OnlineCopyStep?>(null)

    /** Null while the sheet is closed. */
    val step: StateFlow<OnlineCopyStep?> = _step.asStateFlow()

    // Here and not in saved state: they survive a rotation, but are never written to the phone.
    val password = TextFieldState()
    val link = TextFieldState()

    private var selection = BackupExportSelection()
    private var job: Job? = null

    fun startSending() {
        open(OnlineCopyStep.Loading)
        job = viewModelScope.launch { _step.value = OnlineCopyStep.Parts(sync.backupCatalog()) }
    }

    fun startReceiving() = open(OnlineCopyStep.Receive())

    fun choose(parts: BackupExportSelection) {
        selection = parts
        _step.value = OnlineCopyStep.Lock()
    }

    fun keepFor(lifetime: OnlineCopyLifetime) = _step.update { step ->
        if (step is OnlineCopyStep.Lock && !step.busy) step.copy(lifetime = lifetime) else step
    }

    fun makePassword() = password.setTextAndPlaceCursorAtEnd(strongPassword())

    fun send() {
        val step = _step.value as? OnlineCopyStep.Lock ?: return
        if (step.busy || password.text.length < OnlineCopyRepository.MIN_PASSWORD_LENGTH) return
        _step.value = step.copy(busy = true, problem = null)
        val chosen = password.text.toString()
        run(onProblem = { step.copy(problem = it) }) {
            OnlineCopyStep.Sent(copies.send(selection, chosen.toCharArray(), step.lifetime), chosen)
        }
    }

    fun receive() {
        val step = _step.value as? OnlineCopyStep.Receive ?: return
        if (step.busy || link.text.isBlank() || password.text.isEmpty()) return
        _step.value = OnlineCopyStep.Receive(busy = true)
        run(onProblem = { OnlineCopyStep.Receive(problem = it) }) {
            OnlineCopyStep.Received(copies.receive(link.text.toString(), password.text.toString().toCharArray()))
        }
    }

    /** Closes the sheet and stops what it was doing. */
    fun close() {
        job?.cancel()
        _step.value = null
        password.clearText()
        link.clearText()
    }

    fun discardReceived() {
        viewModelScope.launch { copies.discardReceived() }
    }

    private fun open(step: OnlineCopyStep) {
        close()
        _step.value = step
    }

    private fun run(onProblem: (OnlineCopyProblem) -> OnlineCopyStep, work: suspend () -> OnlineCopyStep) {
        job = viewModelScope.launch {
            _step.value = try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: OnlineCopyException) {
                onProblem(error.problem)
            }
        }
    }
}

/** Twelve signs without look-alikes, in groups that are easy to read out loud. */
internal fun strongPassword(): String {
    val random = SecureRandom()
    return List(3) { List(4) { PASSWORD_SIGNS[random.nextInt(PASSWORD_SIGNS.length)] }.joinToString("") }.joinToString("-")
}

private const val PASSWORD_SIGNS = "abcdefghjkmnpqrstuvwxyz23456789"
