package com.tanos.inami.feature.shell.settings.songinfo

import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.health.SourceChoice
import com.tanos.inami.data.health.SourceSetup
import com.tanos.inami.model.SourceKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class SourcePickerState(
    val kinds: List<SourceKind>,
    /** Lists only what fits together well, already ticked. */
    val recommended: Boolean,
    /** Null while the list loads. */
    val choices: List<SourceChoice>? = null,
    val picked: Set<String> = emptySet(),
    val busy: Boolean = false,
    val error: String? = null,
) {
    val pickedChoices: List<SourceChoice> get() = choices.orEmpty().filter { it.id in picked }
}

/** Lets a person add sources for several kinds of info in one go; [onAdded] runs once at least one works. */
internal class SourcePicker(
    private val sources: SourceSetup,
    private val scope: CoroutineScope,
    private val onAdded: () -> Unit = {},
) {
    private val _state = MutableStateFlow<SourcePickerState?>(null)
    val state: StateFlow<SourcePickerState?> = _state.asStateFlow()
    val online: StateFlow<Boolean> get() = sources.online

    private var byKind: Map<SourceKind, List<SourceChoice>> = emptyMap()
    private var work: Job? = null

    fun open(kinds: List<SourceKind>, recommended: Boolean) {
        _state.value = SourcePickerState(kinds, recommended)
        load()
    }

    fun load() {
        val opened = _state.value ?: return
        work?.cancel()
        _state.update { it?.copy(choices = null, error = null) }
        work = scope.launch {
            val results = opened.kinds.associateWith { sources.choices(it) }
            byKind = results.mapValues { (_, result) ->
                result.getOrDefault(emptyList()).filter { it.recommended || !opened.recommended }
            }
            val choices = byKind.values.flatten().distinctBy { it.id }
            val error = results.values.firstNotNullOfOrNull { it.exceptionOrNull() }.takeIf { choices.isEmpty() }
            _state.update { current ->
                current?.copy(
                    choices = choices,
                    picked = if (opened.recommended) choices.mapTo(HashSet()) { it.id } else emptySet(),
                    error = if (choices.isEmpty()) error?.toUserMessage(LOAD_FAILED) ?: LOAD_FAILED else null,
                )
            }
        }
    }

    fun toggle(id: String) = _state.update { state ->
        state?.copy(picked = if (id in state.picked) state.picked - id else state.picked + id, error = null)
    }

    fun confirm() {
        val current = _state.value ?: return
        if (current.busy || current.picked.isEmpty()) return
        val picked = byKind.mapValues { (_, list) -> list.filter { it.id in current.picked } }.filterValues { it.isNotEmpty() }
        if (!online.value && current.pickedChoices.any { it.needsInternet }) {
            picked.forEach { (kind, list) -> sources.enableWhenOnline(kind, list) }
            _state.value = null
            return
        }
        work?.cancel()
        _state.update { it?.copy(busy = true, error = null) }
        work = scope.launch {
            val results = picked.map { (kind, list) -> sources.enable(kind, list) }
            if (results.any { it.isSuccess }) {
                val stillOpen = _state.value != null
                _state.value = null
                if (stillOpen) onAdded()
            } else {
                val error = results.firstNotNullOfOrNull { it.exceptionOrNull() }
                _state.update { it?.copy(busy = false, error = error?.toUserMessage(ADD_FAILED) ?: ADD_FAILED) }
            }
        }
    }

    /** Sources that are being added are still added. */
    fun dismiss() {
        if (_state.value?.busy != true) work?.cancel()
        _state.value = null
    }

    private companion object {
        const val LOAD_FAILED = "Couldn't load the sources"
        const val ADD_FAILED = "Couldn't add the sources"
    }
}
