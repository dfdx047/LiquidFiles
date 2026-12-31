// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.automation

import kotlinx.serialization.Serializable

/** O que a regra faz com cada arquivo que passa nos filtros. */
@Serializable
enum class RuleAction {
    /** Move para [AutomationRule.destDir] (rename atômico no mesmo volume). */
    MOVE,

    /** Copia para [AutomationRule.destDir]. */
    COPY,

    /** Renomeia no próprio lugar usando [AutomationRule.renamePattern]. */
    RENAME,

    /** Envia para a Lixeira do app (reversível). */
    TRASH,
}

/** Política quando o destino já existe. */
@Serializable
enum class ConflictPolicy { SKIP, AUTO_RENAME, OVERWRITE }

/** Quando a regra roda sozinha (além do "Executar agora", sempre disponível). */
@Serializable
enum class RuleTrigger { ON_APP_OPEN, PERIODIC }

/** Regra de automação persistida (JSON no DataStore). */
@Serializable
data class AutomationRule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    /** Pasta de origem (caminho absoluto). */
    val sourceDir: String,
    /** Também procura em subpastas da origem. */
    val includeSubfolders: Boolean = false,
    /** Extensões aceitas, minúsculas e sem ponto; vazio = qualquer. */
    val extensions: List<String> = emptyList(),
    /** Nome deve conter (sem diferenciar maiúsculas); vazio = ignorado. */
    val nameContains: String = "",
    /** Nome deve começar com (sem diferenciar maiúsculas); vazio = ignorado. */
    val namePrefix: String = "",
    /** Idade mínima (horas desde a última modificação); 0 = qualquer. */
    val minAgeHours: Int = 0,
    val action: RuleAction = RuleAction.MOVE,
    /** Pasta de destino (MOVE/COPY). */
    val destDir: String = "",
    /**
     * Padrão do novo nome (RENAME; opcional em MOVE/COPY). Tokens: `{name}`
     * (nome sem extensão), `{ext}`, `{date}` (aaaa-MM-dd da modificação),
     * `{time}` (HHmmss). Sem `{ext}` a extensão original é mantida.
     */
    val renamePattern: String = DEFAULT_PATTERN,
    val conflict: ConflictPolicy = ConflictPolicy.AUTO_RENAME,
    val triggers: Set<RuleTrigger> = emptySet(),
    /** Intervalo do gatilho periódico: 6, 12 ou 24 horas. */
    val periodHours: Int = 24,
    /** Pede ao MediaScanner para indexar o resultado (aparece na Galeria). */
    val scanMedia: Boolean = true,
) {
    companion object {
        const val DEFAULT_PATTERN = "{name}"
        val PERIOD_OPTIONS = listOf(6, 12, 24)
    }
}

/** Uma operação planejada (dry-run) ou executada. */
@Serializable
data class PlannedOp(
    val sourcePath: String,
    /** Destino final (já com a política de conflito aplicada); vazio em TRASH. */
    val targetPath: String,
    val outcome: OpOutcome,
    val detail: String = "",
)

@Serializable
enum class OpOutcome {
    /** Seria/foi executada normalmente. */
    OK,

    /** Destino existia e foi gerado um nome livre. */
    RENAMED,

    /** Destino existia e foi sobrescrito. */
    OVERWRITTEN,

    /** Destino existia e a política mandou pular (ou nada a fazer). */
    SKIPPED,

    /** Falhou (permissão, E/S…). */
    FAILED,
}

/** Resultado de uma execução (ou simulação) de UMA regra. */
@Serializable
data class RuleRunResult(
    val ruleId: String,
    val ruleName: String,
    val at: Long,
    val dryRun: Boolean,
    val trigger: String,
    val ops: List<PlannedOp>,
    val error: String? = null,
) {
    val done: Int get() = ops.count { it.outcome == OpOutcome.OK || it.outcome == OpOutcome.RENAMED || it.outcome == OpOutcome.OVERWRITTEN }
    val skipped: Int get() = ops.count { it.outcome == OpOutcome.SKIPPED }
    val failed: Int get() = ops.count { it.outcome == OpOutcome.FAILED }
}

/** Resumo enxuto guardado no histórico (sem a lista completa de operações). */
@Serializable
data class RuleRunRecord(
    val ruleId: String,
    val ruleName: String,
    val at: Long,
    val dryRun: Boolean,
    val trigger: String,
    val done: Int,
    val skipped: Int,
    val failed: Int,
    val error: String? = null,
)

fun RuleRunResult.toRecord() = RuleRunRecord(ruleId, ruleName, at, dryRun, trigger, done, skipped, failed, error)
