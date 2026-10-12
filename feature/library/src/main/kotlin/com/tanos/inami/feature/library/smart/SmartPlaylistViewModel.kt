package com.tanos.inami.feature.library.smart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SmartPlaylistRepository
import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.Song
import com.tanos.inami.model.SortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SmartPlaylistViewModel @Inject constructor(
    private val repository: SmartPlaylistRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SmartEditorState())
    val state: StateFlow<SmartEditorState> = _state.asStateFlow()

    val preview: StateFlow<List<Song>> =
        _state
            .flatMapLatest { s ->
                if (s.ruleSet.rules.isEmpty()) flowOf(emptyList()) else repository.previewMatches(s.ruleSet)
            }
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun load(smartPlaylistId: Long?) {
        if (smartPlaylistId == null) {
            _state.value = SmartEditorState()
            return
        }
        viewModelScope.launch {
            val ruleSet = runCatching { repository.getRuleSet(smartPlaylistId) }.getOrNull()
            _state.update {
                it.copy(
                    smartPlaylistId = smartPlaylistId,
                    ruleSet = ruleSet?.withCurrentOps() ?: SmartPlaylistRuleSet(RuleCombine.ALL, emptyList()),
                )
            }
        }
    }

    fun setName(name: String) = _state.update { it.copy(name = name, validationError = null) }

    fun setCombine(combine: RuleCombine) =
        _state.update { it.copy(ruleSet = it.ruleSet.copy(combine = combine)) }

    fun addRule() = mutateRules { it + SmartPlaylistRule(RuleField.GENRE, RuleOp.CONTAINS, listOf("")) }

    fun removeRule(index: Int) = mutateRules { rules ->
        rules.toMutableList().also { if (index in it.indices) it.removeAt(index) }
    }

    fun updateField(index: Int, field: RuleField) = updateRule(index) { rule ->
        if (field.supportedOps == rule.field.supportedOps) {
            rule.copy(field = field)
        } else {
            rule.copy(field = field, op = field.supportedOps.firstOrNull() ?: rule.op, values = emptyList())
        }
    }

    fun updateOp(index: Int, op: RuleOp) = updateRule(index) { it.copy(op = op) }

    fun updateValue(index: Int, valueIndex: Int, value: String) = updateRule(index) { rule ->
        val values = rule.values.toMutableList()
        while (values.size <= valueIndex) values.add("")
        values[valueIndex] = value
        rule.copy(values = values)
    }

    fun setLimit(limit: Int?) = _state.update { it.copy(ruleSet = it.ruleSet.copy(limit = limit)) }

    fun setSortOrder(sortOrder: SortOrder) =
        _state.update { it.copy(ruleSet = it.ruleSet.copy(sortOrder = sortOrder)) }

    fun save(onSaved: () -> Unit) {
        val s = _state.value
        if (s.name.isBlank() || s.ruleSet.rules.isEmpty()) {
            _state.update { it.copy(validationError = "Name and at least one rule are required") }
            return
        }
        if (s.ruleSet.rules.any { !it.field.isSupported }) {
            _state.update { it.copy(validationError = "Rating rules aren't supported. Remove them to save.") }
            return
        }
        if (s.ruleSet.rules.any { it.op !in it.field.supportedOps }) {
            _state.update { it.copy(validationError = "Pick a valid condition for every rule.") }
            return
        }
        viewModelScope.launch {
            val id = s.smartPlaylistId
            if (id == null) repository.create(s.name.trim(), s.ruleSet)
            else repository.update(id, s.name.trim(), s.ruleSet)
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = _state.value.smartPlaylistId ?: return
        viewModelScope.launch {
            repository.delete(id)
            onDeleted()
        }
    }

    private fun SmartPlaylistRuleSet.withCurrentOps() = copy(
        rules = rules.map { rule ->
            if (rule.field.isAge && rule.op == RuleOp.LT) rule.copy(op = RuleOp.IN_LAST_DAYS) else rule
        },
    )

    private fun mutateRules(transform: (List<SmartPlaylistRule>) -> List<SmartPlaylistRule>) =
        _state.update { it.copy(ruleSet = it.ruleSet.copy(rules = transform(it.ruleSet.rules)), validationError = null) }

    private fun updateRule(index: Int, transform: (SmartPlaylistRule) -> SmartPlaylistRule) =
        mutateRules { rules ->
            rules.mapIndexed { i, rule -> if (i == index) transform(rule) else rule }
        }
}

data class SmartEditorState(
    val smartPlaylistId: Long? = null,
    val name: String = "",
    val ruleSet: SmartPlaylistRuleSet = SmartPlaylistRuleSet(RuleCombine.ALL, emptyList()),
    val validationError: String? = null,
)
