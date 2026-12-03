package com.example.ai

import com.example.data.model.BudgetCycleUtils
import com.example.data.model.PaymentDirection
import com.example.data.parser.FormatUtils
import com.example.ui.viewmodel.BudgetOverview
import com.example.ui.viewmodel.CategoryBudgetProgress
import java.util.Locale
import kotlin.math.roundToLong

data class MerchantSpendSummary(
    val merchant: String,
    val totalCents: Long,
    val count: Int
)

data class LocalBudgetReport(
    val dailySafeSpendCents: Long?,
    val projectedCycleSpendCents: Long?,
    val overBudgetCategories: List<CategoryBudgetProgress>,
    val nearLimitCategories: List<CategoryBudgetProgress>,
    val topMerchants: List<MerchantSpendSummary>,
    val netSavingsCents: Long?
)

object LocalBudgetAnalyzer {

    fun buildReport(
        overview: BudgetOverview?,
        nowMillis: Long = System.currentTimeMillis()
    ): LocalBudgetReport {
        if (overview == null) {
            return LocalBudgetReport(
                dailySafeSpendCents = null,
                projectedCycleSpendCents = null,
                overBudgetCategories = emptyList(),
                nearLimitCategories = emptyList(),
                topMerchants = emptyList(),
                netSavingsCents = null
            )
        }

        val daysLeft = overview.daysUntilReset
        val dailySafe = if (daysLeft != null && daysLeft > 0 && overview.totalBudgetCents > 0L) {
            overview.remainingCents / daysLeft.toLong()
        } else {
            null
        }

        val range = BudgetCycleUtils.periodRangeForCycleKey(overview.monthKey, overview.resetDay)
        val totalCycleDays = (((range.nextResetMillis - range.startMillis) + 86_399_999L) / 86_400_000L)
            .toInt().coerceAtLeast(1)
        val projectedSpend = if (daysLeft != null && overview.totalSpentCents > 0L) {
            val elapsedDays = (totalCycleDays - daysLeft + 1).coerceIn(1, totalCycleDays)
            ((overview.totalSpentCents.toDouble() / elapsedDays.toDouble()) * totalCycleDays.toDouble()).roundToLong()
        } else {
            null
        }

        val overBudget = overview.categoryProgress.filter {
            it.limitCents > 0L && it.spentCents > it.limitCents
        }
        val nearLimit = overview.categoryProgress.filter {
            it.limitCents > 0L && it.spentCents <= it.limitCents && it.ratio >= 0.80f
        }

        val outgoing = overview.monthTransactions.filter {
            it.resolvedDirection == PaymentDirection.OUTGOING
        }
        val topMerchants = outgoing
            .groupBy { it.merchant.trim().ifBlank { "Bank Payment" } }
            .map { (merchant, txns) ->
                MerchantSpendSummary(
                    merchant = merchant,
                    totalCents = txns.sumOf { it.amountCents },
                    count = txns.size
                )
            }
            .sortedByDescending { it.totalCents }
            .take(5)

        val netSavings = if (overview.totalIncomeCents > 0L) {
            overview.totalIncomeCents - overview.totalSpentCents
        } else {
            null
        }

        return LocalBudgetReport(
            dailySafeSpendCents = dailySafe,
            projectedCycleSpendCents = projectedSpend,
            overBudgetCategories = overBudget,
            nearLimitCategories = nearLimit,
            topMerchants = topMerchants,
            netSavingsCents = netSavings
        )
    }

    fun simulateCutbackCents(categorySpentCents: Long, percentCut: Int): Pair<Long, Long> {
        val clampedPercent = percentCut.coerceIn(0, 100)
        val monthlySaved = (categorySpentCents * clampedPercent) / 100L
        val yearlySaved = monthlySaved * 12L
        return monthlySaved to yearlySaved
    }

    fun answerLocally(
        overview: BudgetOverview?,
        rawQuestion: String
    ): String {
        val cleanedQuestion = BudgetCoachSanitizer.redactSensitiveDetails(rawQuestion)
        val q = cleanedQuestion.lowercase(Locale.UK)

        if (overview == null) {
            return "Your local ledger is still loading. Add a category or payment first so I can calculate figures directly on your phone."
        }
        if (overview.categoryProgress.isEmpty() && overview.monthTransactions.isEmpty()) {
            return "No categories or payments are stored yet for ${overview.periodLabel}. Add starter categories or sync a UK bank alert/statement to see an instant on-device breakdown — nothing ever leaves your device."
        }

        val report = buildReport(overview)
        val activeCategories = overview.categoryProgress.filter { it.spentCents > 0L }
        val topCategory = activeCategories.firstOrNull()

        return buildString {
            appendLine("On-device analysis for ${overview.periodLabel} (100% offline):")
            appendLine()

            when {
                q.contains("daily") || q.contains("day") || q.contains("left") || q.contains("allowance") -> {
                    if (overview.totalBudgetCents <= 0L) {
                        appendLine("• You haven't set category limits yet, so no daily budget allowance can be calculated.")
                    } else if (overview.remainingCents < 0L) {
                        appendLine("• You are ${FormatUtils.formatCents(-overview.remainingCents)} over your ${FormatUtils.formatCents(overview.totalBudgetCents)} budget.")
                    } else if (report.dailySafeSpendCents != null && overview.daysUntilReset != null) {
                        appendLine(
                            "• Daily safe spend: ${FormatUtils.formatCents(report.dailySafeSpendCents)}/day across the ${overview.daysUntilReset} day(s) left before reset (${overview.nextResetDateLabel})."
                        )
                    } else {
                        appendLine(
                            "• Remaining in ${overview.periodLabel}: ${FormatUtils.formatCents(overview.remainingCents)} of ${FormatUtils.formatCents(overview.totalBudgetCents)}."
                        )
                    }
                    if (report.projectedCycleSpendCents != null) {
                        appendLine("• At your current pace, cycle spending projects to ${FormatUtils.formatCents(report.projectedCycleSpendCents)}.")
                    }
                }

                q.contains("over") || q.contains("track") || q.contains("pace") || q.contains("risk") || q.contains("closest") -> {
                    if (report.overBudgetCategories.isNotEmpty()) {
                        appendLine("• Over limit:")
                        report.overBudgetCategories.forEach { cat ->
                            val over = cat.spentCents - cat.limitCents
                            appendLine("  - ${cat.category.name}: ${FormatUtils.formatCents(cat.spentCents)} / ${FormatUtils.formatCents(cat.limitCents)} (${FormatUtils.formatCents(over)} over)")
                        }
                    }
                    if (report.nearLimitCategories.isNotEmpty()) {
                        appendLine("• Above 80% used:")
                        report.nearLimitCategories.forEach { cat ->
                            val pct = (cat.ratio * 100).toInt()
                            appendLine("  - ${cat.category.name}: $pct% used (${FormatUtils.formatCents(cat.remainingCents)} remaining)")
                        }
                    }
                    if (report.overBudgetCategories.isEmpty() && report.nearLimitCategories.isEmpty()) {
                        appendLine("• Every category is currently under 80% of its limit (${FormatUtils.formatCents(overview.totalSpentCents)} spent of ${FormatUtils.formatCents(overview.totalBudgetCents)}).")
                    }
                    report.dailySafeSpendCents?.let { daily ->
                        if (daily >= 0L) {
                            appendLine("• Safe pace until ${overview.nextResetDateLabel}: ${FormatUtils.formatCents(daily)}/day.")
                        }
                    }
                }

                q.contains("reduce") || q.contains("cut") || q.contains("spend") || q.contains("merchant") || q.contains("where") -> {
                    if (topCategory != null) {
                        val (save20Month, save20Year) = simulateCutbackCents(topCategory.spentCents, 20)
                        appendLine(
                            "• Highest spend category: ${topCategory.category.name} at ${FormatUtils.formatCents(topCategory.spentCents)} (${topCategory.transactionCount} payments)."
                        )
                        if (save20Month > 0L) {
                            appendLine(
                                "  Trimming ${topCategory.category.name} by 20% saves ${FormatUtils.formatCents(save20Month)}/cycle (${FormatUtils.formatCents(save20Year)}/year)."
                            )
                        }
                    }
                    if (report.topMerchants.isNotEmpty()) {
                        appendLine("• Largest outlets/payees this cycle:")
                        report.topMerchants.take(3).forEach { m ->
                            val timesLabel = if (m.count == 1) "1 payment" else "${m.count} payments"
                            appendLine("  - ${m.merchant}: ${FormatUtils.formatCents(m.totalCents)} ($timesLabel)")
                        }
                    }
                    val discretionary = activeCategories.filter {
                        val n = it.category.name.lowercase(Locale.UK)
                        n.contains("dining") || n.contains("shopping") || n.contains("entertainment")
                    }
                    if (discretionary.isNotEmpty()) {
                        val discTotal = discretionary.sumOf { it.spentCents }
                        val (cut25Month, _) = simulateCutbackCents(discTotal, 25)
                        appendLine(
                            "• Discretionary total (${discretionary.joinToString { it.category.name }}): ${FormatUtils.formatCents(discTotal)} — a 25% pullback frees ${FormatUtils.formatCents(cut25Month)}."
                        )
                    }
                }

                else -> {
                    appendLine(
                        "• Spent ${FormatUtils.formatCents(overview.totalSpentCents)} of ${FormatUtils.formatCents(overview.totalBudgetCents)} (${(overview.overallRatio * 100).toInt()}% used)."
                    )
                    report.netSavingsCents?.let { net ->
                        val label = if (net >= 0L) "Net surplus" else "Net shortfall"
                        appendLine("• Money In recorded: ${FormatUtils.formatCents(overview.totalIncomeCents)} ($label: ${FormatUtils.formatCents(kotlin.math.abs(net))}).")
                    }
                    report.dailySafeSpendCents?.let { daily ->
                        if (daily >= 0L && overview.daysUntilReset != null) {
                            appendLine("• Keep spending within ${FormatUtils.formatCents(daily)}/day for the remaining ${overview.daysUntilReset} day(s) to finish under budget.")
                        }
                    }
                    if (topCategory != null) {
                        val (save15Month, save15Year) = simulateCutbackCents(topCategory.spentCents, 15)
                        appendLine("• Biggest saving lever: reducing ${topCategory.category.name} (${FormatUtils.formatCents(topCategory.spentCents)}) by 15% frees ${FormatUtils.formatCents(save15Month)}/cycle (${FormatUtils.formatCents(save15Year)}/year).")
                    }
                    val repeated = report.topMerchants.firstOrNull { it.count >= 2 }
                    if (repeated != null) {
                        appendLine("• Repeat spend spot: ${repeated.merchant} (${repeated.count} payments totalling ${FormatUtils.formatCents(repeated.totalCents)}).")
                    }
                }
            }
        }.trim()
    }
}
