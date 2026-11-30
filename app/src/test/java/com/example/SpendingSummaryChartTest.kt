package com.example

import androidx.compose.ui.geometry.Offset
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetTransaction
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.model.PaymentDirection
import com.example.ui.components.SpendingChartCalculator
import com.example.ui.viewmodel.BudgetOverview
import com.example.ui.viewmodel.CategoryBudgetProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendingSummaryChartTest {

    private val groceries = BudgetCategory(
        id = "cat-groceries",
        name = "Groceries",
        monthlyLimitCents = 40000L,
        iconKey = CategoryIcon.CART.name,
        colorKey = CategoryColor.EMERALD.name
    )

    private val transport = BudgetCategory(
        id = "cat-transport",
        name = "Transport",
        monthlyLimitCents = 20000L,
        iconKey = CategoryIcon.CAR.name,
        colorKey = CategoryColor.COBALT.name
    )

    private val dining = BudgetCategory(
        id = "cat-dining",
        name = "Dining",
        monthlyLimitCents = 15000L,
        iconKey = CategoryIcon.RESTAURANT.name,
        colorKey = CategoryColor.TERRACOTTA.name
    )

    @Test
    fun buildChartData_ranksBySpendAndReconcilesUncategorizedTransactions() {
        val uncategorizedTxn = BudgetTransaction(
            id = "txn-other",
            merchant = "Mystery Merchant",
            amountCents = 10000L,
            transactionDateMillis = 1_760_000_000_000L,
            monthKey = "2026-11",
            categoryId = "deleted-cat"
        )
        val incomingSalary = BudgetTransaction(
            id = "txn-income",
            merchant = "Employer Ltd",
            amountCents = 250000L,
            transactionDateMillis = 1_760_000_000_000L,
            monthKey = "2026-11",
            categoryId = "",
            direction = PaymentDirection.INCOMING.name
        )
        val overview = BudgetOverview(
            monthKey = "2026-11",
            totalBudgetCents = 75000L,
            totalSpentCents = 40000L,
            totalIncomeCents = 250000L,
            categoryProgress = listOf(
                CategoryBudgetProgress(category = groceries, spentCents = 20000L, transactionCount = 4),
                CategoryBudgetProgress(category = transport, spentCents = 10000L, transactionCount = 2),
                CategoryBudgetProgress(category = dining, spentCents = 0L, transactionCount = 0)
            ),
            monthTransactions = listOf(uncategorizedTxn, incomingSalary),
            pendingPaymentsCount = 0,
            pendingPaymentsTotalCents = 0L
        )

        val chart = SpendingChartCalculator.buildChartData(overview)

        assertEquals(40000L, chart.totalSpentCents)
        assertEquals(4, chart.slices.size)
        assertEquals(3, chart.arcs.size)
        assertEquals("Groceries", chart.slices.first().label)
        assertEquals("50%", SpendingChartCalculator.formatSharePercent(chart.slices.first().shareRatio))
        assertTrue(chart.slices.any { it.label == "Other Expenses" && it.spentCents == 10000L && !it.isNavigableCategory })
    }

    @Test
    fun hitTestArc_detectsCorrectSliceInsideDonutRing() {
        val overview = BudgetOverview(
            monthKey = "2026-11",
            totalBudgetCents = 60000L,
            totalSpentCents = 30000L,
            categoryProgress = listOf(
                CategoryBudgetProgress(category = groceries, spentCents = 20000L, transactionCount = 2),
                CategoryBudgetProgress(category = transport, spentCents = 10000L, transactionCount = 1)
            ),
            monthTransactions = emptyList(),
            pendingPaymentsCount = 0,
            pendingPaymentsTotalCents = 0L
        )

        val chart = SpendingChartCalculator.buildChartData(overview)
        val center = Offset(100f, 100f)

        // Tap at 3 o'clock inside the ring (within first 240-deg Groceries slice starting at -90 deg)
        val groceriesHit = SpendingChartCalculator.hitTestArc(
            arcs = chart.arcs,
            tapOffset = Offset(180f, 100f),
            center = center,
            innerRadiusPx = 60f,
            outerRadiusPx = 100f
        )
        assertNotNull(groceriesHit)
        assertEquals("cat-groceries", groceriesHit?.id)

        // Tap inside the donut hole -> should return null
        val holeMiss = SpendingChartCalculator.hitTestArc(
            arcs = chart.arcs,
            tapOffset = Offset(105f, 105f),
            center = center,
            innerRadiusPx = 60f,
            outerRadiusPx = 100f
        )
        assertNull(holeMiss)
    }

    @Test
    fun formatSharePercent_handlesTinyAndZeroRatios() {
        assertEquals("0%", SpendingChartCalculator.formatSharePercent(0f))
        assertEquals("<1%", SpendingChartCalculator.formatSharePercent(0.004f))
        assertEquals("42%", SpendingChartCalculator.formatSharePercent(0.421f))
    }
}
