package com.tanos.inami.remote.ui

import com.tanos.inami.remote.session.DefaultInamiSessionManager
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.InamiSessionManager
import com.tanos.inami.remote.session.RemoteSessionMode
import com.tanos.inami.remote.session.RemoteTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The device a connection attempt is trying to reach. Only a session for that device can finish it. */
sealed interface ConnectionGoal {
    val label: String

    fun matches(session: InamiSession): Boolean {
        val device = (session as? InamiSession.Remote)?.device ?: return false
        return when (this) {
            is Device -> device.id == id
            is Manual -> device.lastTarget == target
        }
    }

    data class Device(val id: String, val name: String) : ConnectionGoal {
        override val label: String get() = name
    }

    /** A manual Host/IP + Port; the device ID is learned when the host approves pairing. */
    data class Manual(val target: RemoteTarget) : ConnectionGoal {
        override val label: String get() = target.authority
    }
}

/** What the connection flow shows (FOCUS §127, §59, §132). */
sealed interface ConnectFlowScreen {
    data class Form(val failure: String?) : ConnectFlowScreen

    data class Waiting(val deviceName: String, val code: String?) : ConnectFlowScreen

    /** The chosen device is unreachable; retries follow the session manager's live preference. */
    data class Unreachable(val deviceName: String, val reconnecting: Boolean, val hostStopped: Boolean = false) : ConnectFlowScreen

    data object Done : ConnectFlowScreen
}

/**
 * Screen for [goal] given the current [session]. A session for another device never completes or
 * explains the attempt: an already connected device A cannot finish an attempt to reach B.
 */
fun connectFlowScreen(goal: ConnectionGoal?, session: InamiSession, error: String?): ConnectFlowScreen {
    if (goal == null) return ConnectFlowScreen.Form(error)
    if (!goal.matches(session)) {
        return if (error != null) ConnectFlowScreen.Form(error) else ConnectFlowScreen.Waiting(goal.label, code = null)
    }
    val remote = session as InamiSession.Remote
    val name = remote.device.displayName
    return when (remote) {
        is InamiSession.RemoteConnected -> ConnectFlowScreen.Done
        is InamiSession.Pairing -> ConnectFlowScreen.Waiting(name, remote.verificationCode)
        is InamiSession.Connecting -> ConnectFlowScreen.Waiting(name, code = null)
        is InamiSession.RemoteReconnecting -> ConnectFlowScreen.Unreachable(name, reconnecting = true)
        is InamiSession.RemoteOfflineCache -> ConnectFlowScreen.Unreachable(name, reconnecting = false, hostStopped = remote.hostStopped)
        is InamiSession.ConnectionFailed -> ConnectFlowScreen.Form(RemoteErrorMessages.forFailure(remote.reason, name))
    }
}

/**
 * An attempt started elsewhere (the device selector, startup restore) that this flow can follow.
 * A manual address that is still pairing is followed by its address, since its ID is not known yet.
 */
fun adoptedGoal(session: InamiSession): ConnectionGoal? {
    if (session !is InamiSession.Pairing && session !is InamiSession.Connecting) return null
    val device = (session as InamiSession.Remote).device
    val target = device.lastTarget
    return if (device.id.startsWith(DefaultInamiSessionManager.PROVISIONAL_PREFIX) && target != null) {
        ConnectionGoal.Manual(target)
    } else {
        ConnectionGoal.Device(device.id, device.displayName)
    }
}

/**
 * Connection flow state for one screen: the attempt the user chose (or an adopted one), what the
 * session manager reports for it, and any failure of the call itself. All work goes through
 * [InamiSessionManager]; this only tracks which attempt the screen belongs to.
 */
class RemoteConnectFlow(
    private val sessionManager: InamiSessionManager,
    private val scope: CoroutineScope,
    private val mode: RemoteSessionMode = RemoteSessionMode.CONTROL,
) {
    private data class State(
        val goal: ConnectionGoal?,
        val error: String?,
        val session: InamiSession,
        /** False after Cancel until the cancelled attempt's session is gone, so it is not adopted again. */
        val adopt: Boolean,
    )

    private val state = MutableStateFlow(initialState(sessionManager.activeSession.value))

    val screen: StateFlow<ConnectFlowScreen> = state
        .map { connectFlowScreen(it.goal, it.session, it.error) }
        .stateIn(scope, SharingStarted.Eagerly, state.value.let { connectFlowScreen(it.goal, it.session, it.error) })

    init {
        scope.launch {
            sessionManager.activeSession.collect { session ->
                state.update { current ->
                    val adopt = current.adopt || adoptedGoal(session) == null
                    current.copy(
                        session = session,
                        adopt = adopt,
                        goal = current.goal ?: adoptedGoal(session)?.takeIf { adopt },
                    )
                }
            }
        }
    }

    fun connect(device: InamiDevice) {
        start(ConnectionGoal.Device(device.id, device.displayName)) { sessionManager.connect(device.id, mode) }
    }

    fun connect(target: RemoteTarget) {
        start(ConnectionGoal.Manual(target)) { sessionManager.connect(target, mode) }
    }

    /** Leaves the attempt and returns to this device (FOCUS §59: Cancel). */
    fun cancel() {
        state.update { it.copy(goal = null, error = null, adopt = false) }
        scope.launch {
            val failure = runSessionAction(RemoteSessionAction.USE_THIS_DEVICE) { sessionManager.useLocalDevice() }
            if (failure != null) state.update { it.copy(error = failure) }
        }
    }

    private fun start(goal: ConnectionGoal, call: suspend () -> Unit) {
        state.update { it.copy(goal = goal, error = null) }
        scope.launch {
            val failure = runSessionAction(RemoteSessionAction.CONNECT, call) ?: return@launch
            // The call itself failed, so no session state will explain it; show it on this attempt only.
            state.update { if (it.goal == goal) it.copy(goal = null, error = failure) else it }
        }
    }

    private fun initialState(session: InamiSession) = State(goal = adoptedGoal(session), error = null, session = session, adopt = true)
}

/**
 * Runs one session-manager call. Returns null on success or the plain failure text for [action];
 * cancellation propagates. Callers run their success continuation (closing a sheet) only on null,
 * so a failed call never looks like a success.
 */
suspend fun runSessionAction(action: RemoteSessionAction, call: suspend () -> Unit): String? = try {
    call()
    null
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: com.tanos.inami.remote.session.RemoteSessionFailureException) {
    RemoteErrorMessages.forFailure(failure.failure, failure.deviceName)
} catch (_: Exception) {
    RemoteErrorMessages.forAction(action)
}
