package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.BudgetCycleUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

private val Context.clearLedgerPreferences: DataStore<Preferences> by preferencesDataStore(
    name = "clearledger_preferences"
)

interface BudgetPreferencesSource {
    val budgetResetDay: Flow<Int>
    suspend fun setBudgetResetDay(day: Int)
}

class DataStoreBudgetPreferences(
    context: Context
) : BudgetPreferencesSource {

    private val dataStore = context.applicationContext.clearLedgerPreferences

    override val budgetResetDay: Flow<Int> = dataStore.data.map { prefs ->
        BudgetCycleUtils.clampResetDay(
            prefs[KEY_BUDGET_RESET_DAY] ?: BudgetCycleUtils.DEFAULT_RESET_DAY
        )
    }

    override suspend fun setBudgetResetDay(day: Int) {
        val clamped = BudgetCycleUtils.clampResetDay(day)
        dataStore.edit { prefs ->
            prefs[KEY_BUDGET_RESET_DAY] = clamped
        }
    }

    private companion object {
        val KEY_BUDGET_RESET_DAY = intPreferencesKey("budget_reset_day")
    }
}

class InMemoryBudgetPreferences(
    initialResetDay: Int = BudgetCycleUtils.DEFAULT_RESET_DAY
) : BudgetPreferencesSource {

    private val _resetDay = MutableStateFlow(BudgetCycleUtils.clampResetDay(initialResetDay))

    override val budgetResetDay: Flow<Int> = _resetDay.asStateFlow()

    override suspend fun setBudgetResetDay(day: Int) {
        _resetDay.value = BudgetCycleUtils.clampResetDay(day)
    }
}
