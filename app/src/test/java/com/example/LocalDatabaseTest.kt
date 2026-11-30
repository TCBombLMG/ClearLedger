package com.example

import com.example.data.local.BankAccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.ClearLedgerDao
import com.example.data.local.PendingPaymentEntity
import com.example.data.local.TransactionEntity
import com.example.data.model.AccountType
import com.example.data.parser.BankStatementParser
import com.example.data.repository.BudgetRepository
import com.example.data.security.SecureBankTokenStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import sun.misc.Unsafe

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
            id: String, merchant: String, amountCents: Long, dateMillis: Long, monthKey: String, categoryId: String, note: String?, updatedAtMillis: Long
        ) {
            transactions.value = transactions.value.map {
                if (it.id == id) it.copy(merchant = merchant, amountCents = amountCents, transactionDateMillis = dateMillis, monthKey = monthKey, categoryId = categoryId, note = note, updatedAtMillis = updatedAtMillis)
                else it
            }
        }
        override suspend fun deleteTransaction(id: String) {
            transactions.value = transactions.value.filterNot { it.id == id }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun dummyTokenStore(): SecureBankTokenStore {
        val unsafeField = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = unsafeField.get(null) as Unsafe
        return unsafe.allocateInstance(SecureBankTokenStore::class.java) as SecureBankTokenStore
    }

    @Test
    fun `statement import queues pending payments locally and promotes them into tracked budget transactions`() = runTest {
        val repository = BudgetRepository(
            dao = FakeClearLedgerDao(),
            tokenStore = dummyTokenStore()
        )
        repository.addStarterCategories(emptySet())
        val categories = repository.observeCategories().first()
        val groceriesCat = categories.first { it.name == "Groceries" }

        val csv = """
            Date,Description,Amount
            2026-11-28,TRADER JOE'S,-54.20
            2026-11-27,PAYROLL,1500.00
        """.trimIndent()
        val parsed = BankStatementParser.parse("nov.csv", csv)

        val importResult = repository.saveStatementBankAndQueuePayments(
            institutionName = "Chase",
            accountName = "Total Checking",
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
}
