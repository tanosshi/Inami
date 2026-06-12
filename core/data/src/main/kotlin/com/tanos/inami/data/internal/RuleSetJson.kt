package com.tanos.inami.data.internal

import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.SortOrder
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object RuleSetJson {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(ruleSet: SmartPlaylistRuleSet): String = json.encodeToString(ruleSet.toDto())

    fun decode(raw: String): SmartPlaylistRuleSet? =
        runCatching { json.decodeFromString<RuleSetDto>(raw).toModel() }.getOrNull()

    @Serializable
    private data class RuleSetDto(
        val combine: String,
        val rules: List<RuleDto>,
        val limit: Int? = null,
        val sortOrder: String = SortOrder.TITLE_ASC.name,
    )

    @Serializable
    private data class RuleDto(
        val field: String,
        val op: String,
        val values: List<String>,
    )

    private fun SmartPlaylistRuleSet.toDto() = RuleSetDto(
        combine = combine.name,
        rules = rules.map { RuleDto(it.field.name, it.op.name, it.values) },
        limit = limit,
        sortOrder = sortOrder.name,
    )

    private fun RuleSetDto.toModel() = SmartPlaylistRuleSet(
        combine = enumValueOf<RuleCombine>(combine),
        rules = rules.map {
            SmartPlaylistRule(
                field = enumValueOf<RuleField>(it.field),
                op = enumValueOf<RuleOp>(it.op),
                values = it.values,
            )
        },
        limit = limit,
        sortOrder = runCatching { enumValueOf<SortOrder>(sortOrder) }.getOrDefault(SortOrder.TITLE_ASC),
    )
}
