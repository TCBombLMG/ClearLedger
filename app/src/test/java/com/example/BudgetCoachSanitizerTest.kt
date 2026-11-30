package com.example

import com.example.ai.BudgetCoachSanitizer
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetTransaction
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.ui.viewmodel.BudgetOverview
import com.example.ui.viewmodel.CategoryBudgetProgress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetCoachSanitizerTest {

    @Test
    fun redactSensitiveDetails_stripsUkBankingAndPersonalIdentifiers() {
        val raw = "How can I save on my Monzo account 12-34-56 card 4532 8810 2234 9981 " +
            "acc 12345678, email jane.doe@example.co.uk or phone 07700 900123?"
        val sanitized = BudgetCoachSanitizer.redactSensitiveDetails(raw)

        assertFalse(sanitized.contains("12-34-56"))
        assertFalse(sanitized.contains("4532"))
        assertFalse(sanitized.contains("9981"))
        assertFalse(sanitized.contains("12345678"))
        assertFalse(sanitized.contains("jane.doe@example.co.uk"))
        assertFalse(sanitized.contains("07700"))
        assertTrue(sanitized.contains("[redacted-sort-code]"))
        assertTrue(sanitized.contains("[redacted-card]"))
        assertTrue(sanitized.contains("[redacted-account]"))
        assertTrue(sanitized.contains("[redacted-email]"))
        assertTrue(sanitized.contains("[redacted-phone]"))
    }

    @Test
    fun buildAnonymizedBudgetSummary_sharesOnlyCategoryTotalsWithoutMerchantsBanksOrNotes() {
        val groceries = BudgetCategory(
            id = "cat-groceries",
            name = "Groceries",
            monthlyLimitCents = 30000L,
            iconKey = CategoryIcon.CART.name,
            colorKey = CategoryColor.EMERALD.name
        )
        val dining = BudgetCategory(
            id = "cat-dining",
            name = "Dining",
            monthlyLimitCents = 15000L,
            iconKey = CategoryIcon.RESTAURANT.name,
            colorKey = CategoryColor.TERRACOTTA.name
        )
        val secretTxn = BudgetTransaction(
            id = "txn-1",
            merchant = "Secret Waitrose Soho",
            amountCents = 18550L,
            transactionDateMillis = 1_760_000_000_000L,
            monthKey = "2026-11",
            categoryId = groceries.id,
            bankAccountId = "bank-1",
            bankAccountLabel = "Monzo Current •••• 4821",
            note = "Private lunch with Alex 12-34-56"
        )
        val overview = BudgetOverview(
            monthKey = "2026-11",
            totalBudgetCents = 45000L,
            totalSpentCents = 18550L,
            categoryProgress = listOf(
                CategoryBudgetProgress(category = groceries, spentCents = 18550L, transactionCount = 3),
                CategoryBudgetProgress(category = dining, spentCents = 0L, transactionCount = 0)
            ),
            monthTransactions = listOf(secretTxn),
            pendingPaymentsCount = 1,
            pendingPaymentsTotalCents = 1200L
        )

        val summary = BudgetCoachSanitizer.buildAnonymizedBudgetSummary(overview)

        assertTrue(summary.contains("Groceries"))
        assertTrue(summary.contains("£185.50"))
        assertTrue(summary.contains("£300.00"))
        assertTrue(summary.contains("Dining"))
        assertFalse(summary.contains("Waitrose"))
        assertFalse(summary.contains("Soho"))
        assertFalse(summary.contains("Monzo"))
        assertFalse(summary.contains("4821"))
        assertFalse(summary.contains("Alex"))
        assertFalse(summary.contains("12-34-56"))
    }

    @Test
    fun buildAnonymizedBudgetSummary_handlesNullOverviewSafely() {
        val summary = BudgetCoachSanitizer.buildAnonymizedBudgetSummary(null)
        assertTrue(summary.contains("No category budgets configured yet"))
    }
}
