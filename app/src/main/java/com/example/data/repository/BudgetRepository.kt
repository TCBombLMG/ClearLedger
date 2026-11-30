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
import com.example.data.model.PendingPayment
import com.example.data.model.TransactionSourceType
import com.example.data.parser.CategoryAutoMatcher
import com.example.data.parser.FormatUtils
import com.example.data.parser.ParsedBankPayment
import com.example.data.remote.PlaidAccountsGetRequest
import com.example.data.remote.PlaidApiService
import com.example.data.remote.PlaidCredentials
import com.example.data.remote.PlaidEnvironment
import com.example.data.remote.PlaidExchangeTokenRequest
import com.example.data.remote.PlaidInstitution
import com.example.data.remote.PlaidInstitutionsGetRequest
import com.example.data.remote.PlaidInstitutionsSearchRequest
import com.example.data.remote.PlaidSandboxPublicTokenRequest
import com.example.data.remote.PlaidTransactionsGetRequest
import com.example.data.security.SecureBankTokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToLong

data class BankSyncSummary(
    val addedToPendingCount: Int,
    val skippedDuplicatesCount: Int
)

class BudgetRepository(
    private val dao: ClearLedgerDao,
    private val tokenStore: SecureBankTokenStore
) {
    constructor(context: Context) : this(
        dao = ClearLedgerDatabase.getInstance(context.applicationContext).clearLedgerDao(),
        tokenStore = SecureBankTokenStore(context.applicationContext)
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
            Triple("Groceries", 65000L, CategoryIcon.CART to CategoryColor.EMERALD),
            Triple("Dining", 30000L, CategoryIcon.RESTAURANT to CategoryColor.TERRACOTTA),
            Triple("Transport", 25000L, CategoryIcon.CAR to CategoryColor.COBALT),
            Triple("Utilities", 22000L, CategoryIcon.BOLT to CategoryColor.TEAL),
            Triple("Housing", 180000L, CategoryIcon.HOME to CategoryColor.SLATE),
            Triple("Shopping", 25000L, CategoryIcon.BAG to CategoryColor.PLUM),
            Triple("Entertainment", 15000L, CategoryIcon.MOVIE to CategoryColor.INDIGO),
            Triple("Health", 18000L, CategoryIcon.HEART to CategoryColor.ROSE)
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
        note: String?
    ): Result<Unit> = runCatchingResult {
        val cleanMerchant = merchant.trim()
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(200)
        require(cleanMerchant.length in 1..120) { "Merchant must be 1 to 120 characters." }
        require(amountCents in 1L..1_000_000_000L) { "Amount must be greater than zero." }
        require(categoryId.isNotBlank()) { "Please select a budget category." }
        val now = System.currentTimeMillis()
        dao.insertTransaction(
            TransactionEntity(
                id = UUID.randomUUID().toString(),
                merchant = cleanMerchant,
                amountCents = amountCents,
                transactionDateMillis = transactionDateMillis,
                monthKey = FormatUtils.monthKeyFromMillis(transactionDateMillis),
                categoryId = categoryId,
                bankAccountId = "",
                bankAccountLabel = "Manual Entry",
                sourceType = TransactionSourceType.MANUAL.name,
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
        note: String?
    ): Result<Unit> = runCatchingResult {
        val cleanMerchant = merchant.trim()
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(200)
        require(transactionId.isNotBlank()) { "Transaction ID is required." }
        require(cleanMerchant.length in 1..120) { "Merchant must be 1 to 120 characters." }
        require(amountCents in 1L..1_000_000_000L) { "Amount must be greater than zero." }
        require(categoryId.isNotBlank()) { "Category is required." }
        dao.updateTransaction(
            id = transactionId,
            merchant = cleanMerchant,
            amountCents = amountCents,
            dateMillis = transactionDateMillis,
            monthKey = FormatUtils.monthKeyFromMillis(transactionDateMillis),
            categoryId = categoryId,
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
        require(chosenCategoryId.isNotBlank()) { "Select a category before adding to budget." }
        val now = System.currentTimeMillis()
        val sourceType = when (payment.resolvedSourceType) {
            BankSourceType.PLAID -> TransactionSourceType.PLAID.name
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
            val catId = payment.suggestedCategoryId.ifBlank { fallbackCategoryId }
            if (catId.isBlank()) return@mapNotNull null
            val sourceType = when (payment.resolvedSourceType) {
                BankSourceType.PLAID -> TransactionSourceType.PLAID.name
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

    suspend fun saveStatementBankAndQueuePayments(
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType,
        parsedPayments: List<ParsedBankPayment>,
        categories: List<BudgetCategory>,
        existingPendingExternalIds: Set<String>,
        existingTxnExternalIds: Set<String>
    ): Result<BankSyncSummary> = runCatchingResult {
        val cleanInst = institutionName.trim().take(80)
        val cleanAcc = accountName.trim().take(80)
        val cleanMask = accountMask.trim().filter { it.isDigit() }.takeLast(4)
        require(cleanInst.isNotEmpty()) { "Bank name is required." }
        require(cleanAcc.isNotEmpty()) { "Account name is required." }

        val now = System.currentTimeMillis()
        val accountId = UUID.randomUUID().toString()
        val label = if (cleanMask.isNotBlank()) "$cleanInst •••• $cleanMask" else "$cleanInst $cleanAcc"

        dao.insertBankAccount(
            BankAccountEntity(
                id = accountId,
                institutionName = cleanInst,
                accountName = cleanAcc,
                accountMask = cleanMask,
                accountType = accountType.name,
                sourceType = BankSourceType.STATEMENT.name,
                externalAccountId = null,
                lastSyncedAtMillis = now,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )

        queueParsedPayments(
            bankAccountId = accountId,
            bankAccountLabel = label.take(80),
            sourceType = BankSourceType.STATEMENT,
            parsedPayments = parsedPayments,
            categories = categories,
            existingPendingExternalIds = existingPendingExternalIds,
            existingTxnExternalIds = existingTxnExternalIds
        )
    }

    suspend fun importStatementToExistingAccount(
        account: BankAccount,
        parsedPayments: List<ParsedBankPayment>,
        categories: List<BudgetCategory>,
        existingPendingExternalIds: Set<String>,
        existingTxnExternalIds: Set<String>
    ): Result<BankSyncSummary> = runCatchingResult {
        val summary = queueParsedPayments(
            bankAccountId = account.id,
            bankAccountLabel = account.displayLabel.take(80),
            sourceType = BankSourceType.STATEMENT,
            parsedPayments = parsedPayments,
            categories = categories,
            existingPendingExternalIds = existingPendingExternalIds,
            existingTxnExternalIds = existingTxnExternalIds
        )
        dao.updateBankAccountSyncTime(account.id, System.currentTimeMillis())
        summary
    }

    suspend fun fetchPlaidInstitutions(
        query: String,
        environment: PlaidEnvironment = PlaidEnvironment.SANDBOX
    ): Result<List<PlaidInstitution>> = runCatchingResult {
        check(PlaidCredentials.isConfigured()) {
            "Plaid API credentials are not configured. Set PLAID_CLIENT_ID and PLAID_SECRET in the AI Studio Secrets panel, or use Import CSV / OFX."
        }
        val api = PlaidApiService.create(environment)
        val response = if (query.isBlank()) {
            api.getInstitutions(
                PlaidInstitutionsGetRequest(
                    clientId = PlaidCredentials.clientId(),
                    secret = PlaidCredentials.secret(),
                    count = 20
                )
            )
        } else {
            api.searchInstitutions(
                PlaidInstitutionsSearchRequest(
                    clientId = PlaidCredentials.clientId(),
                    secret = PlaidCredentials.secret(),
                    query = query.trim()
                )
            )
        }
        check(response.isSuccessful) {
            "Plaid returned HTTP ${response.code()}: ${response.message()}"
        }
        response.body()?.institutions.orEmpty()
    }

    suspend fun linkPlaidInstitutionAndSync(
        institution: PlaidInstitution,
        categories: List<BudgetCategory>,
        existingPendingExternalIds: Set<String>,
        existingTxnExternalIds: Set<String>,
        environment: PlaidEnvironment = PlaidEnvironment.SANDBOX
    ): Result<BankSyncSummary> = runCatchingResult {
        check(PlaidCredentials.isConfigured()) {
            "Plaid API credentials are not configured. Add PLAID_CLIENT_ID and PLAID_SECRET in the Secrets panel."
        }

        val api = PlaidApiService.create(environment)
        val publicTokenRes = api.createSandboxPublicToken(
            PlaidSandboxPublicTokenRequest(
                clientId = PlaidCredentials.clientId(),
                secret = PlaidCredentials.secret(),
                institutionId = institution.institutionId
            )
        )
        val publicToken = publicTokenRes.body()?.publicToken
            ?: error("Failed to initialize Plaid bank link (${publicTokenRes.code()}).")

        val exchangeRes = api.exchangePublicToken(
            PlaidExchangeTokenRequest(
                clientId = PlaidCredentials.clientId(),
                secret = PlaidCredentials.secret(),
                publicToken = publicToken
            )
        )
        val accessToken = exchangeRes.body()?.accessToken
            ?: error("Failed to exchange Plaid token (${exchangeRes.code()}).")

        val accountsRes = api.getAccounts(
            PlaidAccountsGetRequest(
                clientId = PlaidCredentials.clientId(),
                secret = PlaidCredentials.secret(),
                accessToken = accessToken
            )
        )
        val primaryAccount = accountsRes.body()?.accounts.orEmpty().firstOrNull()
        val accType = when (primaryAccount?.type?.lowercase(Locale.US)) {
            "depository" -> if (primaryAccount.subtype.equals("savings", ignoreCase = true)) AccountType.SAVINGS else AccountType.CHECKING
            "credit" -> AccountType.CREDIT
            else -> AccountType.OTHER
        }
        val mask = primaryAccount?.mask.orEmpty().take(10)
        val accName = (primaryAccount?.name ?: "Linked Account").take(80)
        val instName = institution.name.ifBlank { "Linked Bank" }.take(80)
        val accountId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        dao.insertBankAccount(
            BankAccountEntity(
                id = accountId,
                institutionName = instName,
                accountName = accName,
                accountMask = mask,
                accountType = accType.name,
                sourceType = BankSourceType.PLAID.name,
                externalAccountId = primaryAccount?.accountId?.take(120),
                lastSyncedAtMillis = now,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )

        tokenStore.saveAccessToken(LOCAL_USER_SCOPE, accountId, accessToken)

        fetchAndQueuePlaidTransactions(
            api = api,
            accessToken = accessToken,
            bankAccountId = accountId,
            bankAccountLabel = if (mask.isNotBlank()) "$instName •••• $mask" else "$instName $accName",
            categories = categories,
            existingPendingExternalIds = existingPendingExternalIds,
            existingTxnExternalIds = existingTxnExternalIds
        )
    }

    suspend fun syncPlaidBankAccount(
        account: BankAccount,
        categories: List<BudgetCategory>,
        existingPendingExternalIds: Set<String>,
        existingTxnExternalIds: Set<String>,
        environment: PlaidEnvironment = PlaidEnvironment.SANDBOX
    ): Result<BankSyncSummary> = runCatchingResult {
        check(PlaidCredentials.isConfigured()) {
            "Plaid credentials missing in Secrets panel."
        }
        val accessToken = tokenStore.getAccessToken(LOCAL_USER_SCOPE, account.id)
            ?: error("On-device encrypted bank token not found. Re-link this institution.")

        val api = PlaidApiService.create(environment)
        val summary = fetchAndQueuePlaidTransactions(
            api = api,
            accessToken = accessToken,
            bankAccountId = account.id,
            bankAccountLabel = account.displayLabel.take(80),
            categories = categories,
            existingPendingExternalIds = existingPendingExternalIds,
            existingTxnExternalIds = existingTxnExternalIds
        )
        dao.updateBankAccountSyncTime(account.id, System.currentTimeMillis())
        summary
    }

    suspend fun unlinkBankAccount(accountId: String): Result<Unit> = runCatchingResult {
        tokenStore.removeAccessToken(LOCAL_USER_SCOPE, accountId)
        dao.deleteBankAccount(accountId)
    }

    private suspend fun fetchAndQueuePlaidTransactions(
        api: PlaidApiService,
        accessToken: String,
        bankAccountId: String,
        bankAccountLabel: String,
        categories: List<BudgetCategory>,
        existingPendingExternalIds: Set<String>,
        existingTxnExternalIds: Set<String>
    ): BankSyncSummary {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val endMillis = System.currentTimeMillis()
        val startMillis = endMillis - 30L * 24 * 60 * 60 * 1000
        val res = api.getTransactions(
            PlaidTransactionsGetRequest(
                clientId = PlaidCredentials.clientId(),
                secret = PlaidCredentials.secret(),
                accessToken = accessToken,
                startDate = dateFormat.format(Date(startMillis)),
                endDate = dateFormat.format(Date(endMillis))
            )
        )
        check(res.isSuccessful) { "Plaid transactions sync failed (${res.code()})." }

        val parsed = res.body()?.transactions.orEmpty()
            .filter { it.amount > 0.0 }
            .mapNotNull { tx ->
                val cents = (tx.amount * 100.0).roundToLong()
                if (cents !in 1L..1_000_000_000L) return@mapNotNull null
                val millis = try {
                    dateFormat.parse(tx.date)?.time
                } catch (_: Exception) {
                    null
                } ?: System.currentTimeMillis()
                val merchant = (tx.merchantName ?: tx.name).ifBlank { "Bank Payment" }.take(120)
                val catHint = tx.category?.joinToString(" ")
                ParsedBankPayment(
                    merchant = merchant,
                    amountCents = cents,
                    paymentDateMillis = millis,
                    externalPaymentId = tx.transactionId.take(160),
                    note = catHint?.take(200)
                )
            }

        return queueParsedPayments(
            bankAccountId = bankAccountId,
            bankAccountLabel = bankAccountLabel,
            sourceType = BankSourceType.PLAID,
            parsedPayments = parsed,
            categories = categories,
            existingPendingExternalIds = existingPendingExternalIds,
            existingTxnExternalIds = existingTxnExternalIds
        )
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
            val suggestedCatId = CategoryAutoMatcher.suggestCategoryId(
                merchant = payment.merchant,
                hintCategory = payment.note,
                categories = categories
            )
            PendingPaymentEntity(
                id = UUID.randomUUID().toString(),
                merchant = payment.merchant.take(120),
                amountCents = payment.amountCents,
                paymentDateMillis = payment.paymentDateMillis,
                suggestedCategoryId = suggestedCatId,
                bankAccountId = bankAccountId.take(128),
                bankAccountLabel = bankAccountLabel.take(80),
                sourceType = sourceType.name,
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

    private companion object {
        const val LOCAL_USER_SCOPE = "local_device"
    }
}
