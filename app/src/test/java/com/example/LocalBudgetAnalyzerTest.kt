package com.example

import com.example.ai.LocalBudgetAnalyzer
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetTransaction
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.model.PaymentDirection
import com.example.ui.viewmodel.BudgetOverview
import com.example.ui.viewmodel.CategoryBudgetProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalBudgetAnalyzerTest {

    private val groceriesCategory = BudgetCategory(
        id = "cat-groceries",
        name = "Groceries",
        monthlyLimitCents = 40_000L, // £400
        iconKey = CategoryIcon.CART.name,
        colorKey = CategoryColor.EMERALD.name
    )

    private val diningCategory = BudgetCategory(
        id = "cat-dining",
        name = "Dining",
        monthlyLimitCents = 10_000L, // £100
        iconKey = CategoryIcon.RESTAURANT.name,
        colorKey = CategoryColor.TERRACOTTA.name
    )

    private val shoppingCategory = BudgetCategory(
        id = "cat-shopping",
        name = "Shopping",
        monthlyLimitCents = 10_000L, // £100
        iconKey = CategoryIcon.BAG.name,
        colorKey = CategoryColor.COBALT.name
    )

    private fun sampleOverview(
        daysUntilReset: Int? = 10,
        groceriesSpent: Long = 35_000L, // 87.5% -> near limit
        diningSpent: Long = 14_000L,    // 140% -> over limit
        shoppingSpent: Long = 6_000L,   // 60% -> healthy
        incomeCents: Long = 120_000L
    ): BudgetOverview {
        val progress = listOf(
            CategoryBudgetProgress(groceriesCategory, groceriesSpent, 4),
            CategoryBudgetProgress(diningCategory, diningSpent, 3),
            CategoryBudgetProgress(shoppingCategory, shoppingSpent, 1)
        ).sortedByDescending { it.spentCents }

        val txns = listOf(
            BudgetTransaction(
                id = "tx-1",
                merchant = "Tesco",
                amountCents = 20_000L,
                categoryId = groceriesCategory.id,
                direction = PaymentDirection.OUTGOING.name
            ),
            BudgetTransaction(
                id = "tx-2",
                merchant = "Tesco",
                amountCents = 15_000L,
                categoryId = groceriesCategory.id,
                direction = PaymentDirection.OUTGOING.name
            ),
            BudgetTransaction(
                id = "tx-3",
                merchant = "Nando's",
                amountCents = 14_000L,
                categoryId = diningCategory.id,
                direction = PaymentDirection.OUTGOING.name
            ),
            BudgetTransaction(
                id = "tx-4",
                merchant = "Argos",
                amountCents = 6_000L,
                categoryId = shoppingCategory.id,
                direction = PaymentDirection.OUTGOING.name
            ),
            BudgetTransaction(
                id = "tx-5",
                merchant = "Employer Payroll",
                amountCents = incomeCents,
                categoryId = "",
                direction = PaymentDirection.INCOMING.name
            )
        )

        return BudgetOverview(
            monthKey = "2026-05",
            totalBudgetCents = 60_000L, // £600
            totalSpentCents = groceriesSpent + diningSpent + shoppingSpent,
            totalIncomeCents = incomeCents,
            categoryProgress = progress,
            monthTransactions = txns,
            pendingPaymentsCount = 0,
            pendingPaymentsTotalCents = 0L,
            resetDay = 1,
            periodLabel = "May 2026",
            nextResetDateLabel = "1 Jun 2026",
            daysUntilReset = daysUntilReset
        )
    }

    @Test
    fun buildReport_handlesNullOverviewSafely() {
        val report = LocalBudgetAnalyzer.buildReport(null)
        assertNull(report.dailySafeSpendCents)
        assertNull(report.projectedCycleSpendCents)
        assertNull(report.netSavingsCents)
        assertTrue(report.overBudgetCategories.isEmpty())
        assertTrue(report.nearLimitCategories.isEmpty())
        assertTrue(report.topMerchants.isEmpty())
    }

    @Test
    fun buildReport_computesDailySafeSpendOverLimitNearLimitAndTopMerchants() {
        val overview = sampleOverview(
            daysUntilReset = 10,
            groceriesSpent = 35_000L,
            diningSpent = 14_000L,
            shoppingSpent = 6_000L,
            incomeCents = 120_000L
        )

        val report = LocalBudgetAnalyzer.buildReport(overview)

        // Remaining = 60_000 - 55_000 = 5_000 over 10 days -> 500p (£5.00)/day
        assertEquals(500L, report.dailySafeSpendCents)
        assertEquals(listOf("Dining"), report.overBudgetCategories.map { it.category.name })
        assertEquals(listOf("Groceries"), report.nearLimitCategories.map { it.category.name })
        // Only outgoing transactions included in top merchants; Tesco aggregated across 2 txns (35,000p)
        assertEquals("Tesco", report.topMerchants.first().merchant)
        assertEquals(35_000L, report.topMerchants.first().totalCents)
        assertEquals(2, report.topMerchants.first().count)
        assertTrue(report.topMerchants.none { it.merchant == "Employer Payroll" })
        // Net savings = 120_000 - 55_000 = 65_000
        assertEquals(65_000L, report.netSavingsCents)
    }

    @Test
    fun simulateCutbackCents_calculatesMonthlyAndAnnualSavingsAndClamps() {
        val (monthly20, yearly20) = LocalBudgetAnalyzer.simulateCutbackCents(20_000L, 20)
        assertEquals(4_000L, monthly20)
        assertEquals(48_000L, yearly20)

        val (clampedLowM, clampedLowY) = LocalBudgetAnalyzer.simulateCutbackCents(20_000L, -15)
        assertEquals(0L, clampedLowM)
        assertEquals(0L, clampedLowY)

        val (clampedHighM, clampedHighY) = LocalBudgetAnalyzer.simulateCutbackCents(20_000L, 150)
        assertEquals(20_000L, clampedHighM)
        assertEquals(240_000L, clampedHighY)
    }

    @Test
    fun answerLocally_routesDailyAllowanceQuestion() {
        val overview = sampleOverview(daysUntilReset = 10)
        val answer = LocalBudgetAnalyzer.answerLocally(overview, "What is my daily allowance left?")
        assertTrue(answer.contains("100% offline"))
        assertTrue(answer.contains("Daily safe spend"))
        assertTrue(answer.contains("£5.00/day"))
    }

    @Test
    fun answerLocally_routesOverBudgetAndTrackQuestion() {
        val overview = sampleOverview()
        val answer = LocalBudgetAnalyzer.answerLocally(overview, "Am I over budget or at risk?")
        assertTrue(answer.contains("Over limit"))
        assertTrue(answer.contains("Dining"))
        assertTrue(answer.contains("Above 80% used"))
        assertTrue(answer.contains("Groceries"))
    }

    @Test
    fun answerLocally_routesReduceSpendAndMerchantsQuestion() {
        val overview = sampleOverview()
        val answer = LocalBudgetAnalyzer.answerLocally(overview, "How can I reduce spending and where does money go?")
        assertTrue(answer.contains("Highest spend category: Groceries"))
        assertTrue(answer.contains("Tesco"))
        assertTrue(answer.contains("Discretionary total"))
    }

    @Test
    fun answerLocally_handlesGeneralSavingQuestionAndEmptyState() {
        val overview = sampleOverview()
        val generalAnswer = LocalBudgetAnalyzer.answerLocally(overview, "Give me a quick saving summary")
        assertTrue(generalAnswer.contains("Money In recorded"))
        assertTrue(generalAnswer.contains("Net surplus"))
        assertTrue(generalAnswer.contains("Repeat spend spot: Tesco"))

        val emptyOverview = BudgetOverview(
            monthKey = "2026-05",
            totalBudgetCents = 0L,
            totalSpentCents = 0L,
            categoryProgress = emptyList(),
            monthTransactions = emptyList(),
            pendingPaymentsCount = 0,
            pendingPaymentsTotalCents = 0L
        )
        val emptyAnswer = LocalBudgetAnalyzer.answerLocally(emptyOverview, "How do I save?")
        assertTrue(emptyAnswer.contains("nothing ever leaves your device"))
    }
}
