package com.tanos.inami.data

import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus
import com.tanos.inami.model.Need
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Tells every screen whether a feature works, and brings the missing step to the place of the tap. */
interface FeatureHealth {
    val prompts: Flow<FeaturePrompt>

    /** Pages the app should open, asked for by a line or a sheet. */
    val destinations: Flow<FeatureDestination>

    fun status(id: FeatureId): Flow<FeatureStatus>

    /** What [id] lacks, or would lack if it were on. */
    fun missing(id: FeatureId): Flow<List<Need>>

    /** Null until the first look at the facts is done. */
    fun statusNow(id: FeatureId): FeatureStatus?

    /**
     * Runs [apply] on the main thread, at once or after the person has done what [id] still needs. Nothing changes if
     * they decline. Without [apply] the setting behind [id] is switched on.
     */
    fun turnOn(id: FeatureId, apply: (suspend () -> Unit)? = null)

    /** Asks for what [id] lacks; used by the line under a switch that is already on. */
    fun fix(id: FeatureId)

    /**
     * A tap somewhere in the app needs [id]. Asks, then runs [retry]. False when nobody can be asked: no screen is
     * open, or [once] is set and the person already said "Not now".
     */
    suspend fun askFor(id: FeatureId, once: Boolean = false, retry: suspend () -> Unit): Boolean

    /** Remembers "Not now", so [id] stops asking by itself. */
    fun notNow(id: FeatureId)

    /** Whether pages may still suggest switching [id] on; false for good after [stopOffering]. */
    fun mayOffer(id: FeatureId): Flow<Boolean> = flowOf(true)

    fun stopOffering(id: FeatureId) = Unit

    fun open(destination: FeatureDestination)

    /** Permissions have no flow of their own; call when the app comes back to the front. */
    fun refreshPermissions()
}

class FeaturePrompt(
    val id: FeatureId,
    val needs: List<Need>,
    val moment: PromptMoment,
    /** Null switches the setting behind [id] on. */
    val apply: (suspend () -> Unit)?,
)

/** For a switch: turning off never asks, turning on goes through [FeatureHealth.turnOn] when it stands for a feature. */
fun FeatureHealth.toggle(id: FeatureId?, on: Boolean, apply: () -> Unit) {
    if (id != null && on) turnOn(id) { apply() } else apply()
}

enum class PromptMoment {
    /** A switch in settings or in the player look. */
    SWITCH,

    /** A button like Download or the heart. */
    USE,

    /** Something was just switched on and works; this makes it complete. */
    FOLLOW_UP,
}

enum class FeatureDestination {
    LAST_FM,
    LAST_FM_KEY,
    YOUTUBE_MUSIC,
    SOULSEEK,
    AUDIO_OUTPUT,
    DATA_AND_OFFLINE,
}

/** For previews and tests: everything works. */
object NoFeatureHealth : FeatureHealth {
    override val prompts: Flow<FeaturePrompt> = emptyFlow()
    override val destinations: Flow<FeatureDestination> = emptyFlow()

    override fun status(id: FeatureId): Flow<FeatureStatus> = flowOf(FeatureStatus.Working)

    override fun missing(id: FeatureId): Flow<List<Need>> = flowOf(emptyList())

    override fun statusNow(id: FeatureId): FeatureStatus = FeatureStatus.Working

    override fun turnOn(id: FeatureId, apply: (suspend () -> Unit)?) {
        if (apply != null) CoroutineScope(Dispatchers.Unconfined).launch { apply() }
    }

    override fun fix(id: FeatureId) = Unit

    override suspend fun askFor(id: FeatureId, once: Boolean, retry: suspend () -> Unit): Boolean = false

    override fun notNow(id: FeatureId) = Unit

    override fun open(destination: FeatureDestination) = Unit

    override fun refreshPermissions() = Unit
}
