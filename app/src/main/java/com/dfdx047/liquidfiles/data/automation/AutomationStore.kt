package com.dfdx047.liquidfiles.data.automation

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.automationDataStore by preferencesDataStore(name = "automation")

/**
 * Persistência das regras e do histórico curto de execuções (DataStore,
 * JSON). Tudo reativo via [Flow] para a tela atualizar sozinha.
 */
class AutomationStore(context: Context) {

    private val store = context.applicationContext.automationDataStore

    companion object {
        private val KEY_RULES = stringPreferencesKey("rules_json")
        private val KEY_HISTORY = stringPreferencesKey("history_json")
        private val KEY_LAST_APP_OPEN_RUN = longPreferencesKey("last_app_open_run")

        /** Quantas execuções ficam no histórico. */
        const val HISTORY_LIMIT = 30

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        private val rulesSerializer = ListSerializer(AutomationRule.serializer())
        private val historySerializer = ListSerializer(RuleRunRecord.serializer())

        internal fun decodeRules(raw: String?): List<AutomationRule> =
            raw?.let { runCatching { json.decodeFromString(rulesSerializer, it) }.getOrNull() }.orEmpty()

        internal fun decodeHistory(raw: String?): List<RuleRunRecord> =
            raw?.let { runCatching { json.decodeFromString(historySerializer, it) }.getOrNull() }.orEmpty()
    }

    val rules: Flow<List<AutomationRule>> = store.data.map { decodeRules(it[KEY_RULES]) }
    val history: Flow<List<RuleRunRecord>> = store.data.map { decodeHistory(it[KEY_HISTORY]) }

    suspend fun currentRules(): List<AutomationRule> = rules.first()

    suspend fun upsert(rule: AutomationRule) = editRules { list ->
        val idx = list.indexOfFirst { it.id == rule.id }
        if (idx >= 0) list.toMutableList().apply { set(idx, rule) } else list + rule
    }

    suspend fun delete(ruleId: String) = editRules { list -> list.filterNot { it.id == ruleId } }

    suspend fun setEnabled(ruleId: String, enabled: Boolean) = editRules { list ->
        list.map { if (it.id == ruleId) it.copy(enabled = enabled) else it }
    }

    private suspend fun editRules(transform: (List<AutomationRule>) -> List<AutomationRule>) {
        store.edit { prefs ->
            val next = transform(decodeRules(prefs[KEY_RULES]))
            prefs[KEY_RULES] = json.encodeToString(rulesSerializer, next)
        }
    }

    suspend fun appendHistory(records: List<RuleRunRecord>) {
        if (records.isEmpty()) return
        store.edit { prefs ->
            val next = (records.sortedByDescending { it.at } + decodeHistory(prefs[KEY_HISTORY])).take(HISTORY_LIMIT)
            prefs[KEY_HISTORY] = json.encodeToString(historySerializer, next)
        }
    }

    suspend fun clearHistory() {
        store.edit { it.remove(KEY_HISTORY) }
    }

    /**
     * Debounce do gatilho "ao abrir o app": devolve `true` (e marca o horário)
     * só se a última execução por abertura foi há pelo menos [minIntervalMs].
     */
    suspend fun claimAppOpenRun(now: Long, minIntervalMs: Long): Boolean {
        var claimed = false
        store.edit { prefs ->
            val last = prefs[KEY_LAST_APP_OPEN_RUN] ?: 0L
            if (now - last >= minIntervalMs) {
                prefs[KEY_LAST_APP_OPEN_RUN] = now
                claimed = true
            }
        }
        return claimed
    }
}
