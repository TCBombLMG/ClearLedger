package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AccountType
import com.example.data.model.BankAccount
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetTransaction
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.model.KnownBankPresets
import com.example.data.model.PaymentDirection
import com.example.data.parser.FormatUtils
import com.example.data.parser.ParsedBankPayment
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.CategoryBudgetProgress

@Composable
fun CategoryIconBadge(
    icon: CategoryIcon,
    color: CategoryColor,
    modifier: Modifier = Modifier,
    sizeDp: Int = 44
) {
    Surface(
        modifier = modifier.size(sizeDp.dp),
        shape = MaterialTheme.shapes.small,
        color = color.container
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon.icon,
                contentDescription = icon.label,
                tint = color.accent,
                modifier = Modifier.size((sizeDp * 0.52f).dp)
            )
        }
    }
}

@Composable
fun CategoryBudgetProgressCard(
    progress: CategoryBudgetProgress,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clampedRatio = progress.ratio.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clampedRatio,
        animationSpec = spring(stiffness = 280f),
        label = "category_progress"
    )
    val statusColor = when {
        progress.ratio >= 1f -> MaterialTheme.colorScheme.error
        progress.ratio >= 0.85f -> WarningAmber
        else -> progress.category.resolvedColor.accent
    }

    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("category_progress_card_${progress.category.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                CategoryIconBadge(
                    icon = progress.category.resolvedIcon,
                    color = progress.category.resolvedColor
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = progress.category.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (progress.transactionCount == 1) "1 payment" else "${progress.transactionCount} payments",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = FormatUtils.formatCents(progress.spentCents),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "of ${FormatUtils.formatCents(progress.limitCents)}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFamily
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                strokeCap = StrokeCap.Round
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val remainingText = if (progress.remainingCents >= 0) {
                    "${FormatUtils.formatCents(progress.remainingCents)} remaining"
                } else {
                    "${FormatUtils.formatCents(-progress.remainingCents)} over budget"
                }
                Text(
                    text = remainingText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (progress.remainingCents < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                val pct = (progress.ratio * 100).toInt()
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddOrEditCategorySheet(
    existingCategory: BudgetCategory?,
    onDismiss: () -> Unit,
    onSave: (name: String, limitCents: Long, icon: CategoryIcon, color: CategoryColor) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(existingCategory) { mutableStateOf(existingCategory?.name.orEmpty()) }
    var limitInput by remember(existingCategory) {
        mutableStateOf(
            existingCategory?.let { String.format("%.2f", it.monthlyLimitCents / 100.0) } ?: "300.00"
        )
    }
    var selectedIcon by remember(existingCategory) {
        mutableStateOf(existingCategory?.resolvedIcon ?: CategoryIcon.CART)
    }
    var selectedColor by remember(existingCategory) {
        mutableStateOf(existingCategory?.resolvedColor ?: CategoryColor.EMERALD)
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existingCategory == null) "New Budget Category" else "Edit Category",
                    style = MaterialTheme.typography.headlineSmall
                )
                if (existingCategory != null && onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_category_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete category",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = name,
                onValueChange = {
                    if (it.length <= 40) name = it
                    errorText = null
                },
                label = { Text("Category Name") },
                placeholder = { Text("e.g., Groceries, Subscriptions") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("category_name_input")
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = limitInput,
                onValueChange = {
                    limitInput = it
                    errorText = null
                },
                label = { Text("Monthly Limit (GBP)") },
                prefix = { Text("£") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("category_limit_input")
            )

            Spacer(Modifier.height(18.dp))

            Text(
                text = "Icon",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CategoryIcon.entries.forEach { iconOption ->
                    val isSelected = iconOption == selectedIcon
                    Surface(
                        onClick = { selectedIcon = iconOption },
                        shape = MaterialTheme.shapes.small,
                        color = if (isSelected) selectedColor.container else MaterialTheme.colorScheme.surfaceContainer,
                        border = if (isSelected) BorderStroke(2.dp, selectedColor.accent) else null,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = iconOption.icon,
                                contentDescription = iconOption.label,
                                tint = if (isSelected) selectedColor.accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = "Accent Color",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CategoryColor.entries.forEach { colorOption ->
                    val isSelected = colorOption == selectedColor
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(colorOption.accent)
                            .border(
                                width = if (isSelected) 3.dp else 0.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { selectedColor = colorOption },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = colorOption.label,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            if (errorText != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = errorText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val trimmed = name.trim()
                        val cents = FormatUtils.parseCurrencyToCents(limitInput)
                        when {
                            trimmed.isEmpty() -> errorText = "Enter a category name"
                            cents == null -> errorText = "Enter a valid monthly budget greater than £0"
                            else -> onSave(trimmed, cents, selectedIcon, selectedColor)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_category_button")
                ) {
                    Text("Save Category")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddOrEditTransactionSheet(
    categories: List<BudgetCategory>,
    existingTransaction: BudgetTransaction?,
    initialCategoryId: String?,
    onDismiss: () -> Unit,
    onSave: (merchant: String, amountCents: Long, dateMillis: Long, categoryId: String, direction: PaymentDirection, note: String?) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var direction by remember(existingTransaction) {
        mutableStateOf(existingTransaction?.resolvedDirection ?: PaymentDirection.OUTGOING)
    }
    var merchant by remember(existingTransaction) {
        mutableStateOf(existingTransaction?.merchant.orEmpty())
    }
    var amountInput by remember(existingTransaction) {
        mutableStateOf(
            existingTransaction?.let { String.format("%.2f", it.amountCents / 100.0) }.orEmpty()
        )
    }
    var selectedCategoryId by remember(existingTransaction, categories, initialCategoryId) {
        mutableStateOf(
            existingTransaction?.categoryId
                ?: initialCategoryId
                ?: categories.firstOrNull()?.id.orEmpty()
        )
    }
    var note by remember(existingTransaction) {
        mutableStateOf(existingTransaction?.note.orEmpty())
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existingTransaction == null) "Add Payment to Budget" else "Edit Payment",
                    style = MaterialTheme.typography.headlineSmall
                )
                if (existingTransaction != null && onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_transaction_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete transaction",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaymentDirection.entries.forEach { option ->
                    val isSelected = direction == option
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            direction = option
                            errorText = null
                        },
                        label = { Text(option.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = if (option == PaymentDirection.INCOMING) {
                                CategoryColor.EMERALD.container
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            selectedLabelColor = if (option == PaymentDirection.INCOMING) {
                                CategoryColor.EMERALD.accent
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            }
                        )
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = merchant,
                onValueChange = {
                    if (it.length <= 120) merchant = it
                    errorText = null
                },
                label = { Text(if (direction == PaymentDirection.INCOMING) "Sender / Source" else "Merchant / Payee") },
                placeholder = {
                    Text(
                        if (direction == PaymentDirection.INCOMING) "e.g., Employer Ltd, HMRC, Alex"
                        else "e.g., Tesco, Pret A Manger, Octopus Energy"
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transaction_merchant_input")
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = amountInput,
                onValueChange = {
                    amountInput = it
                    errorText = null
                },
                label = { Text("Payment Amount (GBP)") },
                prefix = { Text("£") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transaction_amount_input")
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = if (direction == PaymentDirection.INCOMING) "Category (optional for Money In)" else "Budget Category",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            if (categories.isEmpty() && direction == PaymentDirection.OUTGOING) {
                Text(
                    text = "No budget categories yet. Create a category first in the Categories tab.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (direction == PaymentDirection.INCOMING) {
                        FilterChip(
                            selected = selectedCategoryId.isBlank(),
                            onClick = {
                                selectedCategoryId = ""
                                errorText = null
                            },
                            label = { Text("Money In (No Category)") }
                        )
                    }
                    categories.forEach { category ->
                        val selected = category.id == selectedCategoryId
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedCategoryId = category.id
                                errorText = null
                            },
                            label = { Text(category.name) },
                            leadingIcon = {
                                Icon(
                                    imageVector = category.resolvedIcon.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = category.resolvedColor.container,
                                selectedLabelColor = category.resolvedColor.accent,
                                selectedLeadingIconColor = category.resolvedColor.accent
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= 200) note = it },
                label = { Text("Note (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (errorText != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = errorText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val trimmed = merchant.trim()
                        val cents = FormatUtils.parseCurrencyToCents(amountInput)
                        when {
                            trimmed.isEmpty() -> errorText = "Enter a merchant or sender name"
                            cents == null -> errorText = "Enter a valid payment amount greater than £0"
                            direction == PaymentDirection.OUTGOING && selectedCategoryId.isBlank() -> errorText = "Select a budget category"
                            else -> onSave(
                                trimmed,
                                cents,
                                existingTransaction?.transactionDateMillis ?: System.currentTimeMillis(),
                                if (direction == PaymentDirection.INCOMING) selectedCategoryId else selectedCategoryId,
                                direction,
                                note.trim().takeIf { it.isNotEmpty() }
                            )
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_transaction_button")
                ) {
                    Text(if (existingTransaction == null) "Add Payment" else "Save Changes")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BankStatementImportSheet(
    fileName: String,
    parsedPayments: List<ParsedBankPayment>,
    existingAccounts: List<BankAccount>,
    onDismiss: () -> Unit,
    onConfirmImport: (
        existingAccount: BankAccount?,
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedExistingAccount by remember(existingAccounts) {
        mutableStateOf<BankAccount?>(null)
    }
    var institutionName by remember { mutableStateOf("") }
    var accountName by remember { mutableStateOf("Current Account") }
    var accountMask by remember { mutableStateOf("") }
    var accountType by remember { mutableStateOf(AccountType.CHECKING) }
    var errorText by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = "Import Bank Payments",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = fileName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "${parsedPayments.size} outgoing payments detected",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    val totalCents = parsedPayments.sumOf { it.amountCents }
                    Text(
                        text = "Total: ${FormatUtils.formatCents(totalCents)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (parsedPayments.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f)
                        )
                        Spacer(Modifier.height(8.dp))
                        parsedPayments.take(3).forEach { payment ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = payment.merchant,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = FormatUtils.formatCents(payment.amountCents),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            if (existingAccounts.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Attach to Linked Account",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedExistingAccount == null,
                        onClick = { selectedExistingAccount = null },
                        label = { Text("New Bank Account") }
                    )
                    existingAccounts.forEach { acc ->
                        FilterChip(
                            selected = selectedExistingAccount?.id == acc.id,
                            onClick = { selectedExistingAccount = acc },
                            label = { Text(acc.displayLabel) }
                        )
                    }
                }
            }

            if (selectedExistingAccount == null) {
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = institutionName,
                    onValueChange = {
                        if (it.length <= 80) institutionName = it
                        errorText = null
                    },
                    label = { Text("Bank / Card Name") },
                    placeholder = { Text("e.g., Monzo, Starling, Barclays, HSBC UK") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = accountName,
                        onValueChange = { if (it.length <= 80) accountName = it },
                        label = { Text("Account Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = accountMask,
                        onValueChange = { input ->
                            accountMask = input.filter { it.isDigit() }.take(4)
                        },
                        label = { Text("Last 4") },
                        placeholder = { Text("4821") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(104.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AccountType.entries.forEach { type ->
                        FilterChip(
                            selected = accountType == type,
                            onClick = { accountType = type },
                            label = { Text(type.label) }
                        )
                    }
                }
            }

            if (errorText != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = errorText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        if (parsedPayments.isEmpty()) {
                            errorText = "No debit payments found in this statement."
                        } else if (selectedExistingAccount == null && institutionName.trim().isEmpty()) {
                            errorText = "Enter your bank name or select an existing account."
                        } else {
                            onConfirmImport(
                                selectedExistingAccount,
                                institutionName.trim(),
                                accountName.trim().ifBlank { "Current Account" },
                                accountMask.trim(),
                                accountType
                            )
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("confirm_statement_import_button")
                ) {
                    Text("Queue Payments")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LinkBankAlertsSheet(
    isBusy: Boolean,
    onConfirmLink: (
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType,
        packageFilter: String?
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var institutionName by remember { mutableStateOf("") }
    var accountName by remember { mutableStateOf("Primary Card") }
    var accountMask by remember { mutableStateOf("") }
    var accountType by remember { mutableStateOf(AccountType.CHECKING) }
    var packageFilter by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Link Live Bank Alerts",
                    style = MaterialTheme.typography.headlineSmall
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Pick your bank or wallet app below. ClearLedger reads payment notifications directly on your phone with zero external fees.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(14.dp))
            Text(
                text = "Popular Banks & Wallets",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KnownBankPresets.presets.forEach { preset ->
                    val selected = institutionName.equals(preset.institutionName, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = {
                            institutionName = preset.institutionName
                            accountType = preset.defaultAccountType
                            accountName = preset.defaultAccountType.label
                            packageFilter = preset.packageIds.firstOrNull()
                            errorText = null
                        },
                        label = { Text(preset.institutionName) },
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = institutionName,
                onValueChange = {
                    if (it.length <= 80) institutionName = it
                    packageFilter = null
                    errorText = null
                },
                label = { Text("Bank or Wallet Name") },
                placeholder = { Text("e.g., Monzo, Barclays, Nationwide") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("link_bank_name_input")
            )

            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = accountName,
                    onValueChange = { if (it.length <= 80) accountName = it },
                    label = { Text("Account Label") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = accountMask,
                    onValueChange = { input ->
                        accountMask = input.filter { it.isDigit() }.take(4)
                    },
                    label = { Text("Last 4") },
                    placeholder = { Text("4821") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(104.dp)
                )
            }

            Spacer(Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccountType.entries.forEach { type ->
                    FilterChip(
                        selected = accountType == type,
                        onClick = { accountType = type },
                        label = { Text(type.label) }
                    )
                }
            }

            if (errorText != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = errorText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val trimmed = institutionName.trim()
                        if (trimmed.isEmpty()) {
                            errorText = "Select or enter your bank or wallet name."
                        } else {
                            onConfirmLink(
                                trimmed,
                                accountName.trim().ifBlank { accountType.label },
                                accountMask.trim(),
                                accountType,
                                packageFilter
                            )
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("confirm_link_bank_alerts_button")
                ) {
                    Text("Link Alerts")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PasteOrShareAlertSheet(
    initialText: String,
    existingAccounts: List<BankAccount>,
    onParseAlertText: (String, String?) -> List<ParsedBankPayment>,
    onDismiss: () -> Unit,
    onConfirmQueue: (
        parsedPayments: List<ParsedBankPayment>,
        existingAccount: BankAccount?,
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboardManager = LocalClipboardManager.current

    var rawText by remember(initialText) { mutableStateOf(initialText) }
    var selectedExistingAccount by remember(existingAccounts) {
        mutableStateOf(existingAccounts.firstOrNull())
    }
    var institutionName by remember { mutableStateOf("") }
    var accountMask by remember { mutableStateOf("") }
    var accountType by remember { mutableStateOf(AccountType.CHECKING) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val activeBankHint = selectedExistingAccount?.institutionName
        ?: institutionName.trim().takeIf { it.isNotEmpty() }
    val parsedPreview = remember(rawText, activeBankHint) {
        if (rawText.isBlank()) emptyList() else onParseAlertText(rawText, activeBankHint)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Read Bank Alert Text",
                    style = MaterialTheme.typography.headlineSmall
                )
                TextButton(
                    onClick = {
                        val clip = clipboardManager.getText()?.text
                        if (!clip.isNullOrBlank()) {
                            rawText = clip
                            errorText = null
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Paste")
                }
            }

            Text(
                text = "Paste a bank SMS, email receipt, or notification (or share directly from your bank app) to extract payments locally.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = rawText,
                onValueChange = {
                    rawText = it
                    errorText = null
                },
                label = { Text("Bank alert or statement text") },
                placeholder = { Text("e.g., Monzo: You spent £18.45 at PRET A MANGER on card ending in 4821") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("paste_alert_text_input")
            )

            Spacer(Modifier.height(12.dp))

            if (parsedPreview.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val detectedBank = parsedPreview.firstOrNull()?.detectedBankName
                        val countLabel = if (parsedPreview.size == 1) "1 payment detected" else "${parsedPreview.size} payments detected"
                        Text(
                            text = if (!detectedBank.isNullOrBlank()) "$countLabel • $detectedBank rules" else countLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.height(6.dp))
                        parsedPreview.take(4).forEach { payment ->
                            val isIncoming = payment.direction == PaymentDirection.INCOMING
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isIncoming) "${payment.merchant} (Money In)" else payment.merchant,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = (if (isIncoming) "+" else "-") + FormatUtils.formatCents(payment.amountCents),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            } else if (rawText.isNotBlank()) {
                Text(
                    text = "Include an amount (like £24.50) and merchant name so ClearLedger can read it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (existingAccounts.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Assign to Bank Account",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedExistingAccount == null,
                        onClick = { selectedExistingAccount = null },
                        label = { Text("New Bank") }
                    )
                    existingAccounts.forEach { acc ->
                        FilterChip(
                            selected = selectedExistingAccount?.id == acc.id,
                            onClick = { selectedExistingAccount = acc },
                            label = { Text(acc.displayLabel) }
                        )
                    }
                }
            }

            if (selectedExistingAccount == null) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = institutionName,
                        onValueChange = {
                            if (it.length <= 80) institutionName = it
                            errorText = null
                        },
                        label = { Text("Bank Name") },
                        placeholder = { Text("Monzo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = accountMask,
                        onValueChange = { input ->
                            accountMask = input.filter { it.isDigit() }.take(4)
                        },
                        label = { Text("Last 4") },
                        placeholder = { Text("4821") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(104.dp)
                    )
                }
            }

            if (errorText != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = errorText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        when {
                            parsedPreview.isEmpty() -> {
                                errorText = "No payment amount and merchant could be read from that text."
                            }
                            selectedExistingAccount == null && institutionName.trim().isEmpty() -> {
                                onConfirmQueue(
                                    parsedPreview,
                                    null,
                                    parsedPreview.firstOrNull()?.detectedBankName ?: "Bank Alert",
                                    accountType.label,
                                    parsedPreview.firstOrNull()?.cardMask ?: accountMask.trim(),
                                    accountType
                                )
                            }
                            else -> {
                                onConfirmQueue(
                                    parsedPreview,
                                    selectedExistingAccount,
                                    institutionName.trim(),
                                    accountType.label,
                                    accountMask.trim(),
                                    accountType
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("confirm_paste_alerts_button")
                ) {
                    Text("Queue Payments")
                }
            }
        }
    }
}
