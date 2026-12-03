package com.example

import com.example.data.local.BankAccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.ClearLedgerDao
import com.example.data.local.PendingPaymentEntity
import com.example.data.local.TransactionEntity
import com.example.data.model.AccountType
import com.example.data.model.BankSourceType
import com.example.data.model.PaymentDirection
import com.example.data.model.TransactionSourceType
import com.example.data.parser.BankStatementParser
import com.example.data.repository.BudgetRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalDatabaseTest {

    private class FakeClearLedgerDao : ClearLedgerDao {
        private val categories = MutableStateFlow<List<CategoryEntity>>(emptyList())
        private val bankAccounts = MutableStateFlow<List<BankAccountEntity>>(emptyList())
        private val pendingPayments = MutableStateFlow<List<PendingPaymentEntity>>(emptyList())
        private val transactions = MutableStateFlow<List<TransactionEntity>>(emptyList())

        override fun observeCategories(): Flow<List<CategoryEntity>> = categories
        override suspend fun insertCategory(category: CategoryEntity) {
            categories.value = categories.value.filterNot { it.id == category.id } + category
        }
        override suspend fun insertCategories(categories: List<CategoryEntity>) {
            val map = this.categories.value.associateBy { it.id }.toMutableMap()
            categories.forEach { map[it.id] = it }
            this.categories.value = map.values.toList()
        }
        override suspend fun updateCategory(
            id: String, name: String, limitCents: Long, iconKey: String, colorKey: String, updatedAtMillis: Long
        ) {
            categories.value = categories.value.map {
                if (it.id == id) it.copy(name = name, monthlyLimitCents = limitCents, iconKey = iconKey, colorKey = colorKey, updatedAtMillis = updatedAtMillis)
                else it
            }
        }
        override suspend fun deleteCategory(id: String) {
            categories.value = categories.value.filterNot { it.id == id }
        }

        override fun observeBankAccounts(): Flow<List<BankAccountEntity>> = bankAccounts
        override suspend fun insertBankAccount(account: BankAccountEntity) {
            bankAccounts.value = bankAccounts.value.filterNot { it.id == account.id } + account
        }
        override suspend fun updateBankAccountSyncTime(id: String, syncedAtMillis: Long) {
            bankAccounts.value = bankAccounts.value.map {
                if (it.id == id) it.copy(lastSyncedAtMillis = syncedAtMillis, updatedAtMillis = syncedAtMillis) else it
            }
        }
        override suspend fun deleteBankAccount(id: String) {
            bankAccounts.value = bankAccounts.value.filterNot { it.id == id }
        }

        override fun observePendingPayments(): Flow<List<PendingPaymentEntity>> = pendingPayments
        override suspend fun insertPendingPayments(payments: List<PendingPaymentEntity>) {
            val map = pendingPayments.value.associateBy { it.id }.toMutableMap()
            payments.forEach { map[it.id] = it }
            pendingPayments.value = map.values.toList()
        }
        override suspend fun updatePendingCategory(id: String, categoryId: String, updatedAtMillis: Long) {
            pendingPayments.value = pendingPayments.value.map {
                if (it.id == id) it.copy(suggestedCategoryId = categoryId, updatedAtMillis = updatedAtMillis) else it
            }
        }
        override suspend fun deletePendingPayment(id: String) {
            pendingPayments.value = pendingPayments.value.filterNot { it.id == id }
        }

        override fun observeTransactions(): Flow<List<TransactionEntity>> = transactions
        override suspend fun insertTransaction(transaction: TransactionEntity) {
            transactions.value = transactions.value.filterNot { it.id == transaction.id } + transaction
        }
        override suspend fun insertTransactions(transactions: List<TransactionEntity>) {
            val map = this.transactions.value.associateBy { it.id }.toMutableMap()
            transactions.forEach { map[it.id] = it }
            this.transactions.value = map.values.toList()
        }
        override suspend fun updateTransaction(
            id: String, merchant: String, amountCents: Long, dateMillis: Long, monthKey: String, categoryId: String, direction: String, note: String?, updatedAtMillis: Long
        ) {
            transactions.value = transactions.value.map {
                if (it.id == id) it.copy(merchant = merchant, amountCents = amountCents, transactionDateMillis = dateMillis, monthKey = monthKey, categoryId = categoryId, direction = direction, note = note, updatedAtMillis = updatedAtMillis)
                else it
            }
        }
        override suspend fun deleteTransaction(id: String) {
            transactions.value = transactions.value.filterNot { it.id == id }
        }
        override suspend fun deleteAllTransactions() {
            transactions.value = emptyList()
        }
        override suspend fun deleteAllPendingPayments() {
            pendingPayments.value = emptyList()
        }
        override suspend fun deleteAllBankAccounts() {
            bankAccounts.value = emptyList()
        }
        override suspend fun deleteAllCategories() {
            categories.value = emptyList()
        }
    }

    @Test
    fun `UK statement import queues pending payments locally and promotes them into tracked budget transactions`() = runTest {
        val repository = BudgetRepository(dao = FakeClearLedgerDao())
        repository.addStarterCategories(emptySet())
        val categories = repository.observeCategories().first()
        val groceriesCat = categories.first { it.name == "Groceries" }

        val csv = """
            Date,Description,Money Out,Money In
            28/11/2026,TESCO STORES 2314,£54.20,
            27/11/2026,SALARY BACS,,£2500.00
        """.trimIndent()
        val parsed = BankStatementParser.parse("monzo_nov.csv", csv)

        val importResult = repository.saveStatementBankAndQueuePayments(
            institutionName = "Monzo",
            accountName = "Current Account",
            accountMask = "4821",
            accountType = AccountType.CHECKING,
            parsedPayments = parsed,
            categories = categories,
            existingPendingExternalIds = emptySet(),
            existingTxnExternalIds = emptySet()
        )
        assertEquals(1, importResult.getOrThrow().addedToPendingCount)

        val pending = repository.observePendingPayments().first()
        assertEquals(1, pending.size)
        assertEquals(groceriesCat.id, pending.first().suggestedCategoryId)

        repository.approvePendingPaymentToBudget(pending.first(), groceriesCat.id).getOrThrow()

        assertEquals(0, repository.observePendingPayments().first().size)
        val transactions = repository.observeTransactions().first()
        assertEquals(1, transactions.size)
        assertEquals(5420L, transactions.first().amountCents)
        assertEquals(groceriesCat.id, transactions.first().categoryId)
    }

    @Test
    fun `UK notification bank linking and pasted alert queueing work locally with zero external cost`() = runTest {
        val repository = BudgetRepository(dao = FakeClearLedgerDao())
        repository.addStarterCategories(emptySet())
        val categories = repository.observeCategories().first()
        val diningCat = categories.first { it.name == "Dining" }

        repository.linkNotificationBankAccount(
            institutionName = "Monzo",
            accountName = "Personal Current Account",
            accountMask = "4821",
            accountType = AccountType.CHECKING,
            packageFilter = "co.uk.getmondo"
        ).getOrThrow()

        val accounts = repository.observeBankAccounts().first()
        assertEquals(1, accounts.size)
        assertEquals(BankSourceType.NOTIFICATION, accounts.first().resolvedSourceType)

        val alerts = BankStatementParser.parseAlertOrStatementText(
            "Monzo: You spent £18.45 at PRET A MANGER on card ending in 4821"
        )
        val queueResult = repository.queueAlertTextPayments(
            parsedPayments = alerts,
            existingAccount = accounts.first(),
            institutionName = accounts.first().institutionName,
            accountName = accounts.first().accountName,
            accountMask = accounts.first().accountMask,
            accountType = accounts.first().resolvedAccountType,
            sourceType = BankSourceType.NOTIFICATION,
            categories = categories,
            existingPendingExternalIds = emptySet(),
            existingTxnExternalIds = emptySet()
        )
        assertEquals(1, queueResult.getOrThrow().addedToPendingCount)

        val pending = repository.observePendingPayments().first()
        assertEquals(1, pending.size)
        assertEquals("PRET A MANGER", pending.first().merchant)
        assertEquals(diningCat.id, pending.first().suggestedCategoryId)

        repository.approvePendingPaymentToBudget(pending.first(), diningCat.id).getOrThrow()
        val txns = repository.observeTransactions().first()
        assertEquals(1, txns.size)
        assertEquals(TransactionSourceType.NOTIFICATION, txns.first().resolvedSourceType)
        assertEquals(PaymentDirection.OUTGOING, txns.first().resolvedDirection)
        assertEquals(1845L, txns.first().amountCents)
    }

    @Test
    fun `incoming UK bank alert queues as INCOMING and records without requiring expense category`() = runTest {
        val repository = BudgetRepository(dao = FakeClearLedgerDao())

        val incomingAlerts = BankStatementParser.parseAlertOrStatementText(
            "Faster Payment received: £2,500.00 from Employer Ltd."
        )
        assertEquals(1, incomingAlerts.size)
        assertEquals(PaymentDirection.INCOMING, incomingAlerts.first().direction)

        val queueResult = repository.queueAlertTextPayments(
            parsedPayments = incomingAlerts,
            existingAccount = null,
            institutionName = "Starling Bank",
            accountName = "Current Account",
            accountMask = "1234",
            accountType = AccountType.CHECKING,
            sourceType = BankSourceType.NOTIFICATION,
            categories = emptyList(),
            existingPendingExternalIds = emptySet(),
            existingTxnExternalIds = emptySet()
        )
        assertEquals(1, queueResult.getOrThrow().addedToPendingCount)

        val pending = repository.observePendingPayments().first()
        assertEquals(1, pending.size)
        assertEquals(PaymentDirection.INCOMING, pending.first().resolvedDirection)
        assertEquals("", pending.first().suggestedCategoryId)

        repository.approvePendingPaymentToBudget(pending.first(), "").getOrThrow()
        val txns = repository.observeTransactions().first()
        assertEquals(1, txns.size)
        assertEquals(PaymentDirection.INCOMING, txns.first().resolvedDirection)
        assertEquals(250000L, txns.first().amountCents)
    }

    @Test
    fun `eraseAllLocalData wipes categories banks pending payments and transactions`() = runTest {
        val repository = BudgetRepository(dao = FakeClearLedgerDao())
        repository.addStarterCategories(emptySet()).getOrThrow()
        val categories = repository.observeCategories().first()
        repository.linkNotificationBankAccount(
            institutionName = "Lloyds Bank",
            accountName = "Club Lloyds",
            accountMask = "9901",
            accountType = AccountType.CHECKING,
            packageFilter = "com.grppl.android.shell.CMBlloydsTSB73"
        ).getOrThrow()
        repository.addManualTransaction(
            merchant = "Sainsbury's",
            amountCents = 3250L,
            transactionDateMillis = 1_700_000_000_000L,
            categoryId = categories.first().id,
            note = null
        ).getOrThrow()

        assertEquals(true, repository.observeCategories().first().isNotEmpty())
        assertEquals(1, repository.observeBankAccounts().first().size)
        assertEquals(1, repository.observeTransactions().first().size)

        repository.eraseAllLocalData().getOrThrow()

        assertEquals(0, repository.observeCategories().first().size)
        assertEquals(0, repository.observeBankAccounts().first().size)
        assertEquals(0, repository.observePendingPayments().first().size)
        assertEquals(0, repository.observeTransactions().first().size)
    }
}
