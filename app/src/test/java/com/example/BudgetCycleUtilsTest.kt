package com.example

import com.example.data.local.InMemoryBudgetPreferences
import com.example.data.model.BudgetCycleUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class BudgetCycleUtilsTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    private fun utcMillis(year: Int, monthOneBased: Int, day: Int): Long {
        return Calendar.getInstance(utc, Locale.UK).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthOneBased - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 12)
        }.timeInMillis
    }

    @Test
    fun `default reset day 1 uses standard calendar months`() {
        val nov1 = utcMillis(2026, 11, 1)
        val nov30 = utcMillis(2026, 11, 30)
        val dec1 = utcMillis(2026, 12, 1)

        assertEquals("2026-11", BudgetCycleUtils.cycleKeyForMillis(nov1, 1, utc))
        assertEquals("2026-11", BudgetCycleUtils.cycleKeyForMillis(nov30, 1, utc))
        assertEquals("2026-12", BudgetCycleUtils.cycleKeyForMillis(dec1, 1, utc))
        assertEquals("November 2026", BudgetCycleUtils.formatPeriodLabel("2026-11", 1, utc))
    }

    @Test
    fun `custom reset day 25 groups transactions across calendar month boundaries`() {
        val nov24 = utcMillis(2026, 11, 24)
        val nov25 = utcMillis(2026, 11, 25)
        val dec10 = utcMillis(2026, 12, 10)
        val dec24 = utcMillis(2026, 12, 24)
        val dec25 = utcMillis(2026, 12, 25)
        val jan15 = utcMillis(2027, 1, 15)

        assertEquals("2026-10", BudgetCycleUtils.cycleKeyForMillis(nov24, 25, utc))
        assertEquals("2026-11", BudgetCycleUtils.cycleKeyForMillis(nov25, 25, utc))
        assertEquals("2026-11", BudgetCycleUtils.cycleKeyForMillis(dec10, 25, utc))
        assertEquals("2026-11", BudgetCycleUtils.cycleKeyForMillis(dec24, 25, utc))
        assertEquals("2026-12", BudgetCycleUtils.cycleKeyForMillis(dec25, 25, utc))
        assertEquals("2026-12", BudgetCycleUtils.cycleKeyForMillis(jan15, 25, utc))

        assertEquals("25 Nov – 24 Dec 2026", BudgetCycleUtils.formatPeriodLabel("2026-11", 25, utc))
        assertEquals("25 Dec 2026 – 24 Jan 2027", BudgetCycleUtils.formatPeriodLabel("2026-12", 25, utc))
        assertEquals("25 Dec 2026", BudgetCycleUtils.formatNextResetDate("2026-11", 25, utc))
    }

    @Test
    fun `reset day 31 clamps cleanly to last day of shorter months and leap years`() {
        val nov29 = utcMillis(2026, 11, 29)
        val nov30 = utcMillis(2026, 11, 30)
        val feb28NonLeap = utcMillis(2026, 2, 28)
        val feb28Leap = utcMillis(2024, 2, 28)
        val feb29Leap = utcMillis(2024, 2, 29)

        assertEquals("2026-10", BudgetCycleUtils.cycleKeyForMillis(nov29, 31, utc))
        assertEquals("2026-11", BudgetCycleUtils.cycleKeyForMillis(nov30, 31, utc))
        assertEquals("2026-02", BudgetCycleUtils.cycleKeyForMillis(feb28NonLeap, 31, utc))
        assertEquals("2024-01", BudgetCycleUtils.cycleKeyForMillis(feb28Leap, 31, utc))
        assertEquals("2024-02", BudgetCycleUtils.cycleKeyForMillis(feb29Leap, 31, utc))
    }

    @Test
    fun `preferences store clamps reset day within 1 to 31`() = runTest {
        val prefs = InMemoryBudgetPreferences()
        assertEquals(1, prefs.budgetResetDay.first())

        prefs.setBudgetResetDay(25)
        assertEquals(25, prefs.budgetResetDay.first())

        prefs.setBudgetResetDay(0)
        assertEquals(1, prefs.budgetResetDay.first())

        prefs.setBudgetResetDay(99)
        assertEquals(31, prefs.budgetResetDay.first())
    }
}
