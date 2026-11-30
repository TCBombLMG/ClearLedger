package com.example.ai

import com.example.data.parser.FormatUtils
import com.example.ui.viewmodel.BudgetOverview

object BudgetCoachSanitizer {

    private val cardNumberRegex = Regex("""\b(?:\d[ -]?){13,19}\b""")
    private val sortCodeRegex = Regex("""\b\d{2}-\d{2}-\d{2}\b""")
    private val accountNumberRegex = Regex("""(?i)\b(?:acct|account|acc|sort\s*code|iban)[:#\s]*[A-Z0-9-]{6,34}\b""")
    private val emailRegex = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val ukPhoneRegex = Regex("""(?:\+44\s?7\d{3}|07\d{3})[\s-]?\d{3}[\s-]?\d{3}\b""")

    /**
     * Strips accidental personal/banking identifiers (card numbers, UK sort codes, account numbers,
     * email addresses, and UK mobile numbers) from a user's question before inference.
     */
    fun redactSensitiveDetails(rawQuestion: String): String {
        return rawQuestion.trim()
            .replace(emailRegex, "[redacted-email]")
            .replace(sortCodeRegex, "[redacted-sort-code]")
            .replace(cardNumberRegex, "[redacted-card]")
            .replace(accountNumberRegex, "[redacted-account]")
            .replace(ukPhoneRegex, "[redacted-phone]")
            .take(500)
    }

    /**
     * Builds an anonymized aggregate summary containing ONLY category totals vs limits in GBP.
     * Never includes bank names, card digits, merchant names, payment notes, or exact dates.
     */
    fun buildAnonymizedBudgetSummary(overview: BudgetOverview?): String {
        if (overview == null) {
            return "No category budgets configured yet (no figures shared)."
        }
        val monthLabel = FormatUtils.formatMonthLabel(overview.monthKey)
        if (overview.categoryProgress.isEmpty()) {
            return "Month: $monthLabel\nNo categories configured yet (0 categories, £0.00 tracked)."
        }

        return buildString {
            appendLine("Month: $monthLabel")
            appendLine(
                "Overall: spent ${FormatUtils.formatCents(overview.totalSpentCents)} of " +
                    "${FormatUtils.formatCents(overview.totalBudgetCents)} total budget " +
                    "(${(overview.overallRatio * 100).toInt()}% used)"
            )
            if (overview.totalIncomeCents > 0L) {
                appendLine("Money received into banks: ${FormatUtils.formatCents(overview.totalIncomeCents)}")
            }
            appendLine("Anonymized category totals (no merchants, banks, or personal details):")
            overview.categoryProgress.forEach { item ->
                val pct = (item.ratio * 100).toInt()
                appendLine(
                    "- ${item.category.name}: spent ${FormatUtils.formatCents(item.spentCents)} / " +
                        "${FormatUtils.formatCents(item.limitCents)} ($pct% used, ${item.transactionCount} payments)"
                )
            }
        }.trim()
    }
}
