package com.example.data.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class AccountType(val label: String) {
    CHECKING("Checking"),
    SAVINGS("Savings"),
    CREDIT("Credit Card"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String): AccountType =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class BankSourceType(val label: String) {
    PLAID("Plaid Open Banking"),
    STATEMENT("Bank Statement");

    companion object {
        fun fromRaw(raw: String): BankSourceType =
            entries.firstOrNull { it.name == raw } ?: STATEMENT
    }
}

enum class TransactionSourceType(val label: String) {
    PLAID("Plaid Sync"),
    STATEMENT("Bank Statement"),
    MANUAL("Manual Entry");

    companion object {
        fun fromRaw(raw: String): TransactionSourceType =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

enum class CategoryIcon(val label: String, val icon: ImageVector) {
    CART("Groceries", Icons.Rounded.ShoppingCart),
    RESTAURANT("Dining", Icons.Rounded.Restaurant),
    CAR("Transport", Icons.Rounded.DirectionsCar),
    HOME("Housing", Icons.Rounded.Home),
    BOLT("Utilities", Icons.Rounded.Bolt),
    MOVIE("Entertainment", Icons.Rounded.Movie),
    BAG("Shopping", Icons.Rounded.ShoppingBag),
    HEART("Health", Icons.Rounded.Favorite),
    FLIGHT("Travel", Icons.Rounded.Flight),
    SCHOOL("Education", Icons.Rounded.School),
    PETS("Pets", Icons.Rounded.Pets),
    PAYMENTS("General", Icons.Rounded.Payments),
    BANK("Bills", Icons.Rounded.AccountBalance);

    companion object {
        fun fromRaw(raw: String): CategoryIcon =
            entries.firstOrNull { it.name == raw } ?: PAYMENTS
    }
}

enum class CategoryColor(val label: String, val accent: Color, val container: Color) {
    EMERALD("Emerald", Color(0xFF0E6D4D), Color(0xFFD5F5E6)),
    TERRACOTTA("Terracotta", Color(0xFFB45309), Color(0xFFFEF3C7)),
    COBALT("Cobalt", Color(0xFF1D4ED8), Color(0xFFDBEAFE)),
    PLUM("Plum", Color(0xFF7E22CE), Color(0xFFF3E8FF)),
    TEAL("Teal", Color(0xFF0F766E), Color(0xFFCCFBF1)),
    ROSE("Rose", Color(0xFFBE123C), Color(0xFFFFE4E6)),
    INDIGO("Indigo", Color(0xFF4338CA), Color(0xFFE0E7FF)),
    SLATE("Slate", Color(0xFF334155), Color(0xFFE2E8F0));

    companion object {
        fun fromRaw(raw: String): CategoryColor =
            entries.firstOrNull { it.name == raw } ?: EMERALD
    }
}

data class BudgetCategory(
    val id: String = "",
    val name: String = "",
    val monthlyLimitCents: Long = 0L,
    val iconKey: String = CategoryIcon.PAYMENTS.name,
    val colorKey: String = CategoryColor.EMERALD.name,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    val resolvedIcon: CategoryIcon get() = CategoryIcon.fromRaw(iconKey)
    val resolvedColor: CategoryColor get() = CategoryColor.fromRaw(colorKey)
}

data class BankAccount(
    val id: String = "",
    val institutionName: String = "",
    val accountName: String = "",
    val accountMask: String = "",
    val accountType: String = AccountType.CHECKING.name,
    val sourceType: String = BankSourceType.STATEMENT.name,
    val externalAccountId: String? = null,
    val lastSyncedAtMillis: Long? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    val resolvedAccountType: AccountType get() = AccountType.fromRaw(accountType)
    val resolvedSourceType: BankSourceType get() = BankSourceType.fromRaw(sourceType)
    val displayLabel: String
        get() = if (accountMask.isNotBlank()) "$institutionName •••• $accountMask" else "$institutionName $accountName"
}

data class PendingPayment(
    val id: String = "",
    val merchant: String = "",
    val amountCents: Long = 0L,
    val paymentDateMillis: Long = 0L,
    val suggestedCategoryId: String = "",
    val bankAccountId: String = "",
    val bankAccountLabel: String = "",
    val sourceType: String = BankSourceType.STATEMENT.name,
    val externalPaymentId: String = "",
    val note: String? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    val resolvedSourceType: BankSourceType get() = BankSourceType.fromRaw(sourceType)
}

data class BudgetTransaction(
    val id: String = "",
    val merchant: String = "",
    val amountCents: Long = 0L,
    val transactionDateMillis: Long = 0L,
    val monthKey: String = "",
    val categoryId: String = "",
    val bankAccountId: String = "",
    val bankAccountLabel: String = "",
    val sourceType: String = TransactionSourceType.MANUAL.name,
    val externalPaymentId: String = "",
    val note: String? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    val resolvedSourceType: TransactionSourceType get() = TransactionSourceType.fromRaw(sourceType)
}
