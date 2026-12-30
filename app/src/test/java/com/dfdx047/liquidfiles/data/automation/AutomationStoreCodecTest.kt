// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.automation

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationStoreCodecTest {

    @Test
    fun rulesRoundTripAndTolerateGarbage() {
        val rule = AutomationRule(
            id = "1",
            name = "Teste",
            sourceDir = "/storage/emulated/0/Download",
            extensions = listOf("apk"),
            action = RuleAction.TRASH,
            conflict = ConflictPolicy.SKIP,
            triggers = setOf(RuleTrigger.PERIODIC, RuleTrigger.ON_APP_OPEN),
            periodHours = 12,
        )
        val raw = Json.encodeToString(ListSerializer(AutomationRule.serializer()), listOf(rule))
        assertEquals(listOf(rule), AutomationStore.decodeRules(raw))
        assertTrue(AutomationStore.decodeRules("{lixo").isEmpty())
        assertTrue(AutomationStore.decodeRules(null).isEmpty())
        // Campos desconhecidos (versão futura) não quebram a leitura.
        val future = raw.replace("\"name\":", "\"novoCampo\":1,\"name\":")
        assertEquals("Teste", AutomationStore.decodeRules(future).single().name)
    }

    @Test
    fun recordSummarizesCounts() {
        val ops = listOf(
            PlannedOp("a", "b", OpOutcome.OK),
            PlannedOp("c", "d", OpOutcome.RENAMED),
            PlannedOp("e", "f", OpOutcome.SKIPPED),
            PlannedOp("g", "", OpOutcome.FAILED),
        )
        val rec = RuleRunResult("r", "R", 1L, false, "manual", ops).toRecord()
        assertEquals(2, rec.done)
        assertEquals(1, rec.skipped)
        assertEquals(1, rec.failed)
    }
}
