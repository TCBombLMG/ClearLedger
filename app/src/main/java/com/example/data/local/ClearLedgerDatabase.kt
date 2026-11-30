package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.example.data.model.BankAccount
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetTransaction
import com.example.data.model.PendingPayment
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val monthlyLimitCents: Long,
    val iconKey: String,
    val colorKey: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toDomain() = BudgetCategory(
        id = id,
        name = name,
        monthlyLimitCents = monthlyLimitCents,
        iconKey = iconKey,
        colorKey = colorKey,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "bank_accounts")
data class BankAccountEntity(
    @PrimaryKey val id: String,
    val institutionName: String,
    val accountName: String,
    val accountMask: String,
    val accountType: String,
    val sourceType: String,
    val externalAccountId: String?,
    val lastSyncedAtMillis: Long?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toDomain() = BankAccount(
        id = id,
        institutionName = institutionName,
        accountName = accountName,
        accountMask = accountMask,
        accountType = accountType,
        sourceType = sourceType,
        externalAccountId = externalAccountId,
        lastSyncedAtMillis = lastSyncedAtMillis,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "pending_payments")
data class PendingPaymentEntity(
    @PrimaryKey val id: String,
    val merchant: String,
    val amountCents: Long,
    val paymentDateMillis: Long,
    val suggestedCategoryId: String,
    val bankAccountId: String,
    val bankAccountLabel: String,
    val sourceType: String,
    val externalPaymentId: String,
    val note: String?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toDomain() = PendingPayment(
        id = id,
        merchant = merchant,
        amountCents = amountCents,
        paymentDateMillis = paymentDateMillis,
        suggestedCategoryId = suggestedCategoryId,
        bankAccountId = bankAccountId,
        bankAccountLabel = bankAccountLabel,
        sourceType = sourceType,
        externalPaymentId = externalPaymentId,
        note = note,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val id: String,
    val merchant: String,
    val amountCents: Long,
    val transactionDateMillis: Long,
    val monthKey: String,
    val categoryId: String,
    val bankAccountId: String,
    val bankAccountLabel: String,
    val sourceType: String,
    val externalPaymentId: String,
    val note: String?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toDomain() = BudgetTransaction(
        id = id,
        merchant = merchant,
        amountCents = amountCents,
        transactionDateMillis = transactionDateMillis,
        monthKey = monthKey,
        categoryId = categoryId,
        bankAccountId = bankAccountId,
        bankAccountLabel = bankAccountLabel,
        sourceType = sourceType,
        externalPaymentId = externalPaymentId,
        note = note,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

@Dao
interface ClearLedgerDao {

    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<CategoryEntity>)

    @Query(
        "UPDATE categories SET name = :name, monthlyLimitCents = :limitCents, iconKey = :iconKey, colorKey = :colorKey, updatedAtMillis = :updatedAtMillis WHERE id = :id"
    )
    suspend fun updateCategory(
        id: String,
        name: String,
        limitCents: Long,
        iconKey: String,
        colorKey: String,
        updatedAtMillis: Long
    )

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: String)

    @Query("SELECT * FROM bank_accounts ORDER BY createdAtMillis DESC")
    fun observeBankAccounts(): Flow<List<BankAccountEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBankAccount(account: BankAccountEntity)

    @Query("UPDATE bank_accounts SET lastSyncedAtMillis = :syncedAtMillis, updatedAtMillis = :syncedAtMillis WHERE id = :id")
    suspend fun updateBankAccountSyncTime(id: String, syncedAtMillis: Long)

    @Query("DELETE FROM bank_accounts WHERE id = :id")
    suspend fun deleteBankAccount(id: String)

    @Query("SELECT * FROM pending_payments ORDER BY paymentDateMillis DESC")
    fun observePendingPayments(): Flow<List<PendingPaymentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPendingPayments(payments: List<PendingPaymentEntity>)

    @Query("UPDATE pending_payments SET suggestedCategoryId = :categoryId, updatedAtMillis = :updatedAtMillis WHERE id = :id")
    suspend fun updatePendingCategory(id: String, categoryId: String, updatedAtMillis: Long)

    @Query("DELETE FROM pending_payments WHERE id = :id")
    suspend fun deletePendingPayment(id: String)

    @Query("SELECT * FROM transactions ORDER BY transactionDateMillis DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactions(transactions: List<TransactionEntity>)

    @Query(
        "UPDATE transactions SET merchant = :merchant, amountCents = :amountCents, transactionDateMillis = :dateMillis, monthKey = :monthKey, categoryId = :categoryId, note = :note, updatedAtMillis = :updatedAtMillis WHERE id = :id"
    )
    suspend fun updateTransaction(
        id: String,
        merchant: String,
        amountCents: Long,
        dateMillis: Long,
        monthKey: String,
        categoryId: String,
        note: String?,
        updatedAtMillis: Long
    )

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransaction(id: String)

    @Transaction
    suspend fun promotePendingToTransaction(pendingId: String, transaction: TransactionEntity) {
        insertTransaction(transaction)
        deletePendingPayment(pendingId)
    }

    @Transaction
    suspend fun promoteAllPendingToTransactions(items: List<Pair<String, TransactionEntity>>) {
        if (items.isEmpty()) return
        insertTransactions(items.map { it.second })
        items.forEach { (pendingId, _) -> deletePendingPayment(pendingId) }
    }
}

@Database(
    entities = [
        CategoryEntity::class,
        BankAccountEntity::class,
        PendingPaymentEntity::class,
        TransactionEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ClearLedgerDatabase : RoomDatabase() {
    abstract fun clearLedgerDao(): ClearLedgerDao

    companion object {
        @Volatile
        private var INSTANCE: ClearLedgerDatabase? = null

        fun getInstance(context: Context): ClearLedgerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ClearLedgerDatabase::class.java,
                    "clearledger_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
