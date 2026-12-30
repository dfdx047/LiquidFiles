// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.automation

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/** Execução periódica (WorkManager) das regras com gatilho PERIODIC de um intervalo. */
class AutomationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val period = inputData.getInt(KEY_PERIOD_HOURS, 24)
        return runCatching {
            AutomationRunner.runPeriodic(applicationContext, period)
            Result.success()
        }.getOrElse { Result.retry() }
    }

    companion object {
        const val KEY_PERIOD_HOURS = "period_hours"
        private fun uniqueName(hours: Int) = "liquidfiles_automation_${hours}h"

        /**
         * Agenda um trabalho único por intervalo usado (6/12/24 h) e cancela
         * os que nenhuma regra ativa usa mais. `KEEP` preserva o relógio de
         * um agendamento já existente.
         */
        fun sync(context: Context, rules: List<AutomationRule>) {
            val wm = WorkManager.getInstance(context.applicationContext)
            val needed = rules
                .filter { it.enabled && RuleTrigger.PERIODIC in it.triggers }
                .map { it.periodHours }
                .toSet()
            for (hours in AutomationRule.PERIOD_OPTIONS) {
                if (hours in needed) {
                    val request = PeriodicWorkRequestBuilder<AutomationWorker>(hours.toLong(), TimeUnit.HOURS)
                        .setInputData(workDataOf(KEY_PERIOD_HOURS to hours))
                        // Primeira execução só após um intervalo inteiro: salvar a
                        // regra não deve disparar uma execução imediata.
                        .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
                        .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                        .build()
                    wm.enqueueUniquePeriodicWork(uniqueName(hours), ExistingPeriodicWorkPolicy.KEEP, request)
                } else {
                    wm.cancelUniqueWork(uniqueName(hours))
                }
            }
        }
    }
}
