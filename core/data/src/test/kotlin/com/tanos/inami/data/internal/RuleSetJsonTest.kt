package com.tanos.inami.data.internal

import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RuleSetJsonTest {

    @Test
    fun `round trips every rule enum and preserves optional settings`() {
        val rules = RuleField.entries.flatMapIndexed { index, field ->
            RuleOp.entries.map { op ->
                SmartPlaylistRule(field, op, listOf(index.toString(), (index + 1).toString()))
            }
        }
        SortOrder.entries.forEach { sort ->
            val original = SmartPlaylistRuleSet(RuleCombine.ANY, rules, limit = 37, sortOrder = sort)
            assertEquals(original, RuleSetJson.decode(RuleSetJson.encode(original)))
        }
    }

    @Test
    fun `decode tolerates new fields and old payloads but rejects broken enums`() {
        val oldPayload = """{"combine":"ALL","rules":[],"extra":"future"}"""
        assertEquals(
            SmartPlaylistRuleSet(RuleCombine.ALL, emptyList(), sortOrder = SortOrder.TITLE_ASC),
            RuleSetJson.decode(oldPayload),
        )
        assertNull(RuleSetJson.decode("not json"))
        assertNull(RuleSetJson.decode("""{"combine":"NOPE","rules":[]}"""))
    }
}
