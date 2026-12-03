package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetCycleUtils
import com.example.data.model.BudgetTransaction
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.model.PaymentDirection
import com.example.data.model.UiState
import com.example.data.parser.FormatUtils
import com.example.ui.components.CategoryBudgetProgressCard
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.MonthlySpendingSummaryChartCard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.BudgetOverview

@Composable
fun OverviewScreen(
    overviewState: UiState<BudgetOverview>,
    categoriesMap: Map<String, BudgetCategory>,
    onShiftMonth: (Int) -> Unit,
    onNavigateToBankSync: () -> Unit,
    onNavigateToCategories: () -> Unit,
    onNavigateToActivity: (String?) -> Unit,
    onNavigateToCoach: () -> Unit,
    onAddStarterCategories: () -> Unit,
    onAddManualPayment: () -> Unit,
    onEditTransaction: (BudgetTransaction) -> Unit,
    onOpenResetSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    when (overviewState) {
        UiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = overviewState.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        is UiState.Success -> {
            val overview = overviewState.data
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    MonthSelectorRow(
                        periodLabel = overview.periodLabel,
                        onPrevious = { onShiftMonth(-1) },
                        onNext = { onShiftMonth(1) }
                    )
                }

                item {
                    MonthlyHeroCard(
                        overview = overview,
                        onOpenResetSettings = onOpenResetSettings
                    )
                }

                item {
                    MonthlySpendingSummaryChartCard(
                        overview = overview,
                        onSelectCategoryForActivity = onNavigateToActivity
                    )
                }

                if (overview.pendingPaymentsCount > 0) {
                    item {
                        AnimatedVisibility(visible = true) {
                            PendingBankPaymentsCallout(
                                count = overview.pendingPaymentsCount,
                                totalCents = overview.pendingPaymentsTotalCents,
                                onReviewClick = onNavigateToBankSync
                            )
                        }
                    }
                }

                item {
                    Card(
                        onClick = onNavigateToCoach,
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("overview_ask_coach_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "On-Device Saving Insights",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Analyze spending & simulate savings offline — nothing leaves your phone",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Ask",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (overview.categoryProgress.isEmpty()) {
                    item {
                        EmptyBudgetSetupCard(
                            onAddStarters = onAddStarterCategories,
                            onImportStatement = onNavigateToBankSync,
                            onCreateCategory = onNavigateToCategories
                        )
                    }
                } else {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Category Budgets",
                                style = MaterialTheme.typography.titleLarge
                            )
                            TextButton(onClick = onNavigateToCategories) {
                                Text("Manage")
                            }
                        }
                    }

                    items(overview.categoryProgress, key = { it.category.id }) { progress ->
                        CategoryBudgetProgressCard(
                            progress = progress,
                            onClick = { onNavigateToActivity(progress.category.id) }
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recent Payments",
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (overview.monthTransactions.isNotEmpty()) {
                            TextButton(onClick = { onNavigateToActivity(null) }) {
                                Text("See All")
                            }
                        }
                    }
                }

                if (overview.monthTransactions.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "No payments tracked for ${overview.periodLabel}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Sync a linked bank, import a CSV/OFX statement, or add a payment manually.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilledTonalButton(onClick = onNavigateToBankSync) {
                                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Bank Sync")
                                    }
                                    Button(onClick = onAddManualPayment) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Add Payment")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(overview.monthTransactions.take(5), key = { it.id }) { txn ->
                        val category = categoriesMap[txn.categoryId]
                        TransactionRowCard(
                            transaction = txn,
                            category = category,
                            onClick = { onEditTransaction(txn) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthSelectorRow(
    periodLabel: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onPrevious,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("prev_month_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = "Previous month"
            )
        }
        Text(
            text = periodLabel,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        IconButton(
            onClick = onNext,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("next_month_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Next month"
            )
        }
    }
}

@Composable
private fun MonthlyHeroCard(
    overview: BudgetOverview,
    onOpenResetSettings: () -> Unit
) {
    val clampedRatio = overview.overallRatio.coerceIn(0f, 1f)
    val animatedRatio by animateFloatAsState(
        targetValue = clampedRatio,
        animationSpec = spring(stiffness = 260f),
        label = "hero_progress"
    )
    val indicatorColor = when {
        overview.overallRatio >= 1f -> MaterialTheme.colorScheme.error
        overview.overallRatio >= 0.85f -> WarningAmber
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        )
                    )
                )
                .padding(20.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.overview_monthly_budget),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                        shape = CircleShape
                    ) {
                        Text(
                            text = "${(overview.overallRatio * 100).toInt()}% used",
                            style = MaterialTheme.typography.labelSmall,
                            color = indicatorColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    text = FormatUtils.formatCents(overview.totalSpentCents),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = if (overview.totalBudgetCents > 0L) {
                        val rem = overview.remainingCents
                        if (rem >= 0) {
                            "${FormatUtils.formatCents(rem)} left of ${FormatUtils.formatCents(overview.totalBudgetCents)} budgeted"
                        } else {
                            "${FormatUtils.formatCents(-rem)} over ${FormatUtils.formatCents(overview.totalBudgetCents)} budget"
                        }
                    } else {
                        "Set category limits to track monthly targets"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )

                Spacer(Modifier.height(16.dp))

                LinearProgressIndicator(
                    progress = { animatedRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape),
                    color = indicatorColor,
                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                    strokeCap = StrokeCap.Round
                )

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (overview.totalIncomeCents > 0L) {
                        Surface(
                            color = CategoryColor.EMERALD.container.copy(alpha = 0.9f),
                            shape = CircleShape
                        ) {
                            Text(
                                text = "+${FormatUtils.formatCents(overview.totalIncomeCents)} money in",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = CategoryColor.EMERALD.accent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    Surface(
                        onClick = onOpenResetSettings,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                        shape = CircleShape,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("overview_reset_day_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            val daysNote = overview.daysUntilReset?.let { " • ${it}d left" }.orEmpty()
                            Text(
                                text = "${BudgetCycleUtils.shortResetBadge(overview.resetDay)}$daysNote",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingBankPaymentsCallout(
    count: Int,
    totalCents: Long,
    onReviewClick: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.AccountBalance,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$count ${stringResource(R.string.overview_pending_review_title)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = "Total ${FormatUtils.formatCents(totalCents)} waiting to be added",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onReviewClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary
                ),
                modifier = Modifier.testTag("review_pending_cta")
            ) {
                Text(stringResource(R.string.overview_review_cta))
            }
        }
    }
}

@Composable
private fun EmptyBudgetSetupCard(
    onAddStarters: () -> Unit,
    onImportStatement: () -> Unit,
    onCreateCategory: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_ledger),
                contentDescription = "Budget setup illustration",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(MaterialTheme.shapes.medium),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.overview_empty_title),
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.overview_empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onAddStarters,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("add_starter_categories_button")
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.categories_add_starter))
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCreateCategory,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Custom Category")
                }
                FilledTonalButton(
                    onClick = onImportStatement,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Link Bank")
                }
            }
        }
    }
}

@Composable
fun TransactionRowCard(
    transaction: BudgetTransaction,
    category: BudgetCategory?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("transaction_row_${transaction.id}")
    ) {
        val isIncoming = transaction.resolvedDirection == PaymentDirection.INCOMING
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CategoryIconBadge(
                icon = category?.resolvedIcon ?: if (isIncoming) CategoryIcon.BANK else CategoryIcon.PAYMENTS,
                color = if (isIncoming && category == null) CategoryColor.EMERALD else (category?.resolvedColor ?: CategoryColor.SLATE),
                sizeDp = 42
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = transaction.merchant,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    append(category?.name ?: if (isIncoming) "Money In" else "Uncategorized")
                    append(" • ")
                    append(FormatUtils.formatShortDate(transaction.transactionDateMillis))
                    if (transaction.bankAccountLabel.isNotBlank()) {
                        append(" • ")
                        append(transaction.bankAccountLabel)
                    }
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = (if (isIncoming) "+" else "-") + FormatUtils.formatCents(transaction.amountCents),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = if (isIncoming) CategoryColor.EMERALD.accent else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
