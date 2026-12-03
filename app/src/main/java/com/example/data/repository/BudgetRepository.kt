package com.example.data.repository

import android.content.Context
import com.example.data.local.BankAccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.ClearLedgerDao
import com.example.data.local.ClearLedgerDatabase
import com.example.data.local.PendingPaymentEntity
import com.example.data.local.TransactionEntity
import com.example.data.model.AccountType
import com.example.data.model.BankAccount
import com.example.data.model.BankSourceType
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetTransaction
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.model.PaymentDirection
import com.example.data.model.PendingPayment
import com.example.data.model.TransactionSourceType
import com.example.data.parser.CategoryAutoMatcher
import com.example.data.parser.FormatUtils
import com.example.data.parser.ParsedBankPayment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

data class BankSyncSummary(
    val addedToPendingCount: Int,
    val skippedDuplicatesCount: Int
)

class BudgetRepository(
    private val dao: ClearLedgerDao
) {
    constructor(context: Context) : this(
        dao = ClearLedgerDatabase.getInstance(context.applicationContext).clearLedgerDao()
    )

    fun observeCategories(): Flow<List<BudgetCategory>> =
        dao.observeCategories().map { list -> list.map { it.toDomain() } }

    fun observeBankAccounts(): Flow<List<BankAccount>> =
        dao.observeBankAccounts().map { list -> list.map { it.toDomain() } }

    fun observePendingPayments(): Flow<List<PendingPayment>> =
        dao.observePendingPayments().map { list -> list.map { it.toDomain() } }

    fun observeTransactions(): Flow<List<BudgetTransaction>> =
        dao.observeTransactions().map { list -> list.map { it.toDomain() } }

    suspend fun createCategory(
        name: String,
        monthlyLimitCents: Long,
        icon: CategoryIcon,
        color: CategoryColor
    ): Result<Unit> = runCatchingResult {
        val cleanName = name.trim()
        require(cleanName.length in 1..40) { "Category name must be 1 to 40 characters." }
        require(monthlyLimitCents in 1L..1_000_000_000L) { "Monthly limit must be greater than zero." }
        val now = System.currentTimeMillis()
        dao.insertCategory(
            CategoryEntity(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                monthlyLimitCents = monthlyLimitCents,
                iconKey = icon.name,
                colorKey = color.name,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
    }

    suspend fun updateCategory(
        categoryId: String,
        name: String,
        monthlyLimitCents: Long,
        icon: CategoryIcon,
        color: CategoryColor
    ): Result<Unit> = runCatchingResult {
        val cleanName = name.trim()
        require(categoryId.isNotBlank()) { "Category ID is required." }
        require(cleanName.length in 1..40) { "Category name must be 1 to 40 characters." }
        require(monthlyLimitCents in 1L..1_000_000_000L) { "Monthly limit must be greater than zero." }
        dao.updateCategory(
            id = categoryId,
            name = cleanName,
            limitCents = monthlyLimitCents,
            iconKey = icon.name,
            colorKey = color.name,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    suspend fun deleteCategory(categoryId: String): Result<Unit> = runCatchingResult {
        require(categoryId.isNotBlank()) { "Category ID is required." }
        dao.deleteCategory(categoryId)
    }

    suspend fun addStarterCategories(existingNames: Set<String>): Result<Int> = runCatchingResult {
        val now = System.currentTimeMillis()
        val starters = listOf(
            Triple("Groceries", 45000L, CategoryIcon.CART to CategoryColor.EMERALD),
            Triple("Dining", 20000L, CategoryIcon.RESTAURANT to CategoryColor.TERRACOTTA),
            Triple("Transport", 18000L, CategoryIcon.CAR to CategoryColor.COBALT),
            Triple("Utilities", 20000L, CategoryIcon.BOLT to CategoryColor.TEAL),
            Triple("Housing", 120000L, CategoryIcon.HOME to CategoryColor.SLATE),
            Triple("Shopping", 15000L, CategoryIcon.BAG to CategoryColor.PLUM),
            Triple("Entertainment", 10000L, CategoryIcon.MOVIE to CategoryColor.INDIGO),
            Triple("Health", 10000L, CategoryIcon.HEART to CategoryColor.ROSE)
        ).filter { (name, _, _) -> existingNames.none { it.equals(name, ignoreCase = true) } }

        if (starters.isEmpty()) return@runCatchingResult 0

        val entities = starters.map { (name, limit, style) ->
            CategoryEntity(
                id = UUID.randomUUID().toString(),
                name = name,
                monthlyLimitCents = limit,
                iconKey = style.first.name,
                colorKey = style.second.name,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        }
        dao.insertCategories(entities)
        entities.size
    }

    suspend fun addManualTransaction(
        merchant: String,
        amountCents: Long,
        transactionDateMillis: Long,
        categoryId: String,
        direction: PaymentDirection = PaymentDirection.OUTGOING,
        note: String?
    ): Result<Unit> = runCatchingResult {
        val cleanMerchant = merchant.trim()
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(200)
        require(cleanMerchant.length in 1..120) { "Merchant must be 1 to 120 characters." }
        require(amountCents in 1L..1_000_000_000L) { "Amount must be greater than zero." }
        if (direction == PaymentDirection.OUTGOING) {
            require(categoryId.isNotBlank()) { "Please select a budget category." }
        }
        val now = System.currentTimeMillis()
        dao.insertTransaction(
            TransactionEntity(
                id = UUID.randomUUID().toString(),
                merchant = cleanMerchant,
                amountCents = amountCents,
                transactionDateMillis = transactionDateMillis,
                monthKey = FormatUtils.monthKeyFromMillis(transactionDateMillis),
                categoryId = if (direction == PaymentDirection.INCOMING) categoryId else categoryId,
                bankAccountId = "",
                bankAccountLabel = "Manual Entry",
                sourceType = TransactionSourceType.MANUAL.name,
                direction = direction.name,
                externalPaymentId = "",
                note = cleanNote,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
    }

    suspend fun updateTransaction(
        transactionId: String,
        merchant: String,
        amountCents: Long,
        transactionDateMillis: Long,
        categoryId: String,
        direction: PaymentDirection = PaymentDirection.OUTGOING,
        note: String?
    ): Result<Unit> = runCatchingResult {
        val cleanMerchant = merchant.trim()
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(200)
        require(transactionId.isNotBlank()) { "Transaction ID is required." }
        require(cleanMerchant.length in 1..120) { "Merchant must be 1 to 120 characters." }
        require(amountCents in 1L..1_000_000_000L) { "Amount must be greater than zero." }
        if (direction == PaymentDirection.OUTGOING) {
            require(categoryId.isNotBlank()) { "Category is required." }
        }
        dao.updateTransaction(
            id = transactionId,
            merchant = cleanMerchant,
            amountCents = amountCents,
            dateMillis = transactionDateMillis,
            monthKey = FormatUtils.monthKeyFromMillis(transactionDateMillis),
            categoryId = categoryId,
            direction = direction.name,
            note = cleanNote,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    suspend fun deleteTransaction(transactionId: String): Result<Unit> = runCatchingResult {
        dao.deleteTransaction(transactionId)
    }

    suspend fun updatePendingPaymentCategory(paymentId: String, categoryId: String): Result<Unit> =
        runCatchingResult {
            dao.updatePendingCategory(
                id = paymentId,
                categoryId = categoryId,
                updatedAtMillis = System.currentTimeMillis()
            )
        }

    suspend fun approvePendingPaymentToBudget(
        payment: PendingPayment,
        chosenCategoryId: String
    ): Result<Unit> = runCatchingResult {
        require(payment.id.isNotBlank()) { "Pending payment ID missing." }
        val direction = payment.resolvedDirection
        if (direction == PaymentDirection.OUTGOING) {
            require(chosenCategoryId.isNotBlank()) { "Select a category before adding to budget." }
        }
        val now = System.currentTimeMillis()
        val sourceType = when (payment.resolvedSourceType) {
            BankSourceType.NOTIFICATION -> TransactionSourceType.NOTIFICATION.name
            BankSourceType.STATEMENT -> TransactionSourceType.STATEMENT.name
        }
        dao.promotePendingToTransaction(
            pendingId = payment.id,
            transaction = TransactionEntity(
                id = UUID.randomUUID().toString(),
                merchant = payment.merchant.take(120),
                amountCents = payment.amountCents,
                transactionDateMillis = payment.paymentDateMillis,
                monthKey = FormatUtils.monthKeyFromMillis(payment.paymentDateMillis),
                categoryId = chosenCategoryId,
                bankAccountId = payment.bankAccountId,
                bankAccountLabel = payment.bankAccountLabel.take(80),
                sourceType = sourceType,
                direction = direction.name,
                externalPaymentId = payment.externalPaymentId.take(160),
                note = payment.note?.take(200),
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
    }

    suspend fun approveAllPendingPayments(
        payments: List<PendingPayment>,
        fallbackCategoryId: String
    ): Result<Int> = runCatchingResult {
        if (payments.isEmpty()) return@runCatchingResult 0
        val now = System.currentTimeMillis()
        val pairs = payments.mapNotNull { payment ->
            val direction = payment.resolvedDirection
            val catId = if (direction == PaymentDirection.INCOMING) {
                payment.suggestedCategoryId
            } else {
                payment.suggestedCategoryId.ifBlank { fallbackCategoryId }
            }
            if (direction == PaymentDirection.OUTGOING && catId.isBlank()) return@mapNotNull null
            val sourceType = when (payment.resolvedSourceType) {
                BankSourceType.NOTIFICATION -> TransactionSourceType.NOTIFICATION.name
                BankSourceType.STATEMENT -> TransactionSourceType.STATEMENT.name
            }
            payment.id to TransactionEntity(
                id = UUID.randomUUID().toString(),
                merchant = payment.merchant.take(120),
                amountCents = payment.amountCents,
                transactionDateMillis = payment.paymentDateMillis,
                monthKey = FormatUtils.monthKeyFromMillis(payment.paymentDateMillis),
                categoryId = catId,
                bankAccountId = payment.bankAccountId,
                bankAccountLabel = payment.bankAccountLabel.take(80),
                sourceType = sourceType,
                direction = direction.name,
                externalPaymentId = payment.externalPaymentId.take(160),
                note = payment.note?.take(200),
                createdAtMillis = now,
                updatedAtMillis = now
            )
        }
        dao.promoteAllPendingToTransactions(pairs)
        pairs.size
    }

    suspend fun dismissPendingPayment(paymentId: String): Result<Unit> = runCatchingResult {
        dao.deletePendingPayment(paymentId)
    }

    suspend fun linkNotificationBankAccount(
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType,
        packageFilter: String?
    ): Result<Unit> = runCatchingResult {
        val cleanInst = institutionName.trim().take(80)
        val cleanAcc = accountName.trim().ifBlank { accountType.label }.take(80)
        val cleanMask = accountMask.trim().filter { it.isDigit() }.takeLast(4)
        val cleanPackage = packageFilter?.trim()?.takeIf { it.isNotEmpty() }?.take(120)
        require(cleanInst.isNotEmpty()) { "Bank or wallet name is required." }

        val now = System.currentTimeMillis()
        dao.insertBankAccount(
            BankAccountEntity(
                id = UUID.randomUUID().toString(),
                institutionName = cleanInst,
                accountName = cleanAcc,
                accountMask = cleanMask,
                accountType = accountType.name,
                sourceType = BankSourceType.NOTIFICATION.name,
                externalAccountId = cleanPackage,
                lastSyncedAtMillis = null,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
    }

    suspend fun saveStatementBankAndQueuePayments(
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType,
        parsedPayments: List<ParsedBankPayment>,
        categories: List<BudgetCategory>,
        existingPendingExternalIds: Set<String>,
        existingTxnExternalIds: Set<String>
    ): Result<BankSyncSummary> = queueAlertTextPayments(
        parsedPayments = parsedPayments,
        existingAccount = null,
        institutionName = institutionName,
        accountName = accountName,
        accountMask = accountMask,
        accountType = accountType,
        sourceType = BankSourceType.STATEMENT,
        categories = categories,
        existingPendingExternalIds = existingPendingExternalIds,
        existingTxnExternalIds = existingTxnExternalIds
    )

    suspend fun importStatementToExistingAccount(
        account: BankAccount,
        parsedPayments: List<ParsedBankPayment>,
        categories: List<BudgetCategory>,
        existingPendingExternalIds: Set<String>,
        existingTxnExternalIds: Set<String>
    ): Result<BankSyncSummary> = queueAlertTextPayments(
        parsedPayments = parsedPayments,
        existingAccount = account,
        institutionName = account.institutionName,
        accountName = account.accountName,
        accountMask = account.accountMask,
        accountType = account.resolvedAccountType,
        sourceType = account.resolvedSourceType,
        categories = categories,
        existingPendingExternalIds = existingPendingExternalIds,
        existingTxnExternalIds = existingTxnExternalIds
    )

    suspend fun queueAlertTextPayments(
        parsedPayments: List<ParsedBankPayment>,
        existingAccount: BankAccount?,
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType,
        sourceType: BankSourceType,
        categories: List<BudgetCategory>,
        existingPendingExternalIds: Set<String>,
        existingTxnExternalIds: Set<String>
    ): Result<BankSyncSummary> = runCatchingResult {
        val now = System.currentTimeMillis()
        if (existingAccount != null) {
            val summary = queueParsedPayments(
                bankAccountId = existingAccount.id,
                bankAccountLabel = existingAccount.displayLabel.take(80),
                sourceType = sourceType,
                parsedPayments = parsedPayments,
                categories = categories,
                existingPendingExternalIds = existingPendingExternalIds,
                existingTxnExternalIds = existingTxnExternalIds
            )
            dao.updateBankAccountSyncTime(existingAccount.id, now)
            summary
        } else {
            val cleanInst = institutionName.trim().ifBlank { "Bank Alert" }.take(80)
            val cleanAcc = accountName.trim().ifBlank { accountType.label }.take(80)
            val cleanMask = accountMask.trim().filter { it.isDigit() }.takeLast(4)
            val accountId = UUID.randomUUID().toString()
            val label = if (cleanMask.isNotBlank()) "$cleanInst •••• $cleanMask" else "$cleanInst $cleanAcc"

            dao.insertBankAccount(
                BankAccountEntity(
                    id = accountId,
                    institutionName = cleanInst,
                    accountName = cleanAcc,
                    accountMask = cleanMask,
                    accountType = accountType.name,
                    sourceType = sourceType.name,
                    externalAccountId = null,
                    lastSyncedAtMillis = now,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )

            queueParsedPayments(
                bankAccountId = accountId,
                bankAccountLabel = label.take(80),
                sourceType = sourceType,
                parsedPayments = parsedPayments,
                categories = categories,
                existingPendingExternalIds = existingPendingExternalIds,
                existingTxnExternalIds = existingTxnExternalIds
            )
        }
    }

    suspend fun unlinkBankAccount(accountId: String): Result<Unit> = runCatchingResult {
        dao.deleteBankAccount(accountId)
    }

    suspend fun eraseAllLocalData(): Result<Unit> = runCatchingResult {
        dao.clearAllLocalData()
    }

    private suspend fun queueParsedPayments(
        bankAccountId: String,
        bankAccountLabel: String,
        sourceType: BankSourceType,
        parsedPayments: List<ParsedBankPayment>,
        categories: List<BudgetCategory>,
        existingPendingExternalIds: Set<String>,
        existingTxnExternalIds: Set<String>
    ): BankSyncSummary {
        var skipped = 0
        val uniquePayments = parsedPayments.filter { p ->
            val duplicate = p.externalPaymentId.isNotBlank() &&
                (p.externalPaymentId in existingPendingExternalIds || p.externalPaymentId in existingTxnExternalIds)
            if (duplicate) skipped++
            !duplicate
        }

        val now = System.currentTimeMillis()
        val entities = uniquePayments.map { payment ->
            val suggestedCatId = if (payment.direction == PaymentDirection.OUTGOING) {
                CategoryAutoMatcher.suggestCategoryId(
                    merchant = payment.merchant,
                    hintCategory = payment.note,
                    categories = categories
                )
            } else {
                ""
            }
            PendingPaymentEntity(
                id = UUID.randomUUID().toString(),
                merchant = payment.merchant.take(120),
                amountCents = payment.amountCents,
                paymentDateMillis = payment.paymentDateMillis,
                suggestedCategoryId = suggestedCatId,
                bankAccountId = bankAccountId.take(128),
                bankAccountLabel = bankAccountLabel.take(80),
                sourceType = sourceType.name,
                direction = payment.direction.name,
                externalPaymentId = payment.externalPaymentId.take(160),
                note = payment.note?.take(200),
                createdAtMillis = now,
                updatedAtMillis = now
            )
        }
        if (entities.isNotEmpty()) {
            dao.insertPendingPayments(entities)
        }
        return BankSyncSummary(addedToPendingCount = entities.size, skippedDuplicatesCount = skipped)
    }

    private suspend inline fun <T> runCatchingResult(crossinline block: suspend () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
