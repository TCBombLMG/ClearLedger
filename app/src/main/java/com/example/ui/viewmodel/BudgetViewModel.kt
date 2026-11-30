package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AccountType
import com.example.data.model.BankAccount
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetTransaction
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.model.PendingPayment
import com.example.data.model.UiState
import com.example.data.parser.BankStatementParser
import com.example.data.parser.FormatUtils
import com.example.data.parser.ParsedBankPayment
import com.example.data.remote.PlaidCredentials
import com.example.data.remote.PlaidEnvironment
import com.example.data.remote.PlaidInstitution
import com.example.data.repository.BudgetRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CategoryBudgetProgress(
    val category: BudgetCategory,
    val spentCents: Long,
    val transactionCount: Int
) {
    val limitCents: Long get() = category.monthlyLimitCents
    val remainingCents: Long get() = limitCents - spentCents
    val ratio: Float
        get() = if (limitCents > 0L) (spentCents.toFloat() / limitCents.toFloat()) else 0f
}

data class BudgetOverview(
    val monthKey: String,
    val totalBudgetCents: Long,
    val totalSpentCents: Long,
    val categoryProgress: List<CategoryBudgetProgress>,
    val monthTransactions: List<BudgetTransaction>,
    val pendingPaymentsCount: Int,
    val pendingPaymentsTotalCents: Long
) {
    val remainingCents: Long get() = totalBudgetCents - totalSpentCents
    val overallRatio: Float
        get() = if (totalBudgetCents > 0L) (totalSpentCents.toFloat() / totalBudgetCents.toFloat()) else 0f
}

class BudgetViewModel(
    private val repository: BudgetRepository
) : ViewModel() {

    private val _selectedMonthKey = MutableStateFlow(FormatUtils.currentMonthKey())
    val selectedMonthKey: StateFlow<String> = _selectedMonthKey.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _plaidInstitutions = MutableStateFlow<UiState<List<PlaidInstitution>>?>(null)
    val plaidInstitutions: StateFlow<UiState<List<PlaidInstitution>>?> = _plaidInstitutions.asStateFlow()

    val categoriesState: StateFlow<UiState<List<BudgetCategory>>> =
        repository.observeCategories().asUiState("Failed to load budget categories")

    val bankAccountsState: StateFlow<UiState<List<BankAccount>>> =
        repository.observeBankAccounts().asUiState("Failed to load linked banks")

    val pendingPaymentsState: StateFlow<UiState<List<PendingPayment>>> =
        repository.observePendingPayments().asUiState("Failed to load incoming payments")

    val transactionsState: StateFlow<UiState<List<BudgetTransaction>>> =
        repository.observeTransactions().asUiState("Failed to load transactions")

    val overviewState: StateFlow<UiState<BudgetOverview>> = combine(
        _selectedMonthKey,
        categoriesState,
        transactionsState,
        pendingPaymentsState
    ) { monthKey, catState, txnState, pendingState ->
        when {
            catState is UiState.Error -> UiState.Error(catState.message)
            txnState is UiState.Error -> UiState.Error(txnState.message)
            pendingState is UiState.Error -> UiState.Error(pendingState.message)
            catState is UiState.Success && txnState is UiState.Success && pendingState is UiState.Success -> {
                val categories = catState.data
                val monthTransactions = txnState.data.filter { it.monthKey == monthKey }
                val spentByCategory = monthTransactions.groupBy { it.categoryId }
                val progress = categories.map { cat ->
                    val list = spentByCategory[cat.id].orEmpty()
                    CategoryBudgetProgress(
                        category = cat,
                        spentCents = list.sumOf { it.amountCents },
                        transactionCount = list.size
                    )
                }.sortedByDescending { it.spentCents }

                val totalBudget = categories.sumOf { it.monthlyLimitCents }
                val totalSpent = monthTransactions.sumOf { it.amountCents }
                val pending = pendingState.data
                UiState.Success(
                    BudgetOverview(
                        monthKey = monthKey,
                        totalBudgetCents = totalBudget,
                        totalSpentCents = totalSpent,
                        categoryProgress = progress,
                        monthTransactions = monthTransactions,
                        pendingPaymentsCount = pending.size,
                        pendingPaymentsTotalCents = pending.sumOf { it.amountCents }
                    )
                )
            }
            else -> UiState.Loading
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading
    )

    private fun <T> Flow<List<T>>.asUiState(fallbackError: String): StateFlow<UiState<List<T>>> =
        this.map<List<T>, UiState<List<T>>> { UiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(UiState.Error(error.localizedMessage ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun shiftMonth(deltaMonths: Int) {
        _selectedMonthKey.value = FormatUtils.shiftMonthKey(_selectedMonthKey.value, deltaMonths)
    }

    fun createCategory(name: String, limitCents: Long, icon: CategoryIcon, color: CategoryColor) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createCategory(name, limitCents, icon, color)
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { "Category \"$name\" created" },
                onFailure = { it.localizedMessage ?: "Could not create category" }
            )
        }
    }

    fun updateCategory(
        categoryId: String,
        name: String,
        limitCents: Long,
        icon: CategoryIcon,
        color: CategoryColor
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateCategory(categoryId, name, limitCents, icon, color)
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { "Updated \"$name\"" },
                onFailure = { it.localizedMessage ?: "Could not update category" }
            )
        }
    }

    fun deleteCategory(categoryId: String, name: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteCategory(categoryId)
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { "Removed \"$name\"" },
                onFailure = { it.localizedMessage ?: "Could not delete category" }
            )
        }
    }

    fun addStarterCategories() {
        val current = (categoriesState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.addStarterCategories(current.map { it.name }.toSet())
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { count ->
                    if (count > 0) "Added $count starter budget categories"
                    else "All starter categories already exist"
                },
                onFailure = { it.localizedMessage ?: "Failed to add starter categories" }
            )
        }
    }

    fun addManualTransaction(
        merchant: String,
        amountCents: Long,
        dateMillis: Long,
        categoryId: String,
        note: String?
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.addManualTransaction(merchant, amountCents, dateMillis, categoryId, note)
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { "Added ${FormatUtils.formatCents(amountCents)} to budget" },
                onFailure = { it.localizedMessage ?: "Failed to add payment" }
            )
        }
    }

    fun updateTransaction(
        transactionId: String,
        merchant: String,
        amountCents: Long,
        dateMillis: Long,
        categoryId: String,
        note: String?
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateTransaction(
                transactionId, merchant, amountCents, dateMillis, categoryId, note
            )
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { "Transaction updated" },
                onFailure = { it.localizedMessage ?: "Failed to update transaction" }
            )
        }
    }

    fun deleteTransaction(transactionId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteTransaction(transactionId)
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { "Transaction removed" },
                onFailure = { it.localizedMessage ?: "Failed to remove transaction" }
            )
        }
    }

    fun updatePendingPaymentCategory(paymentId: String, categoryId: String) {
        viewModelScope.launch {
            val result = repository.updatePendingPaymentCategory(paymentId, categoryId)
            result.onFailure {
                _statusBanner.value = it.localizedMessage ?: "Could not update category"
            }
        }
    }

    fun approvePendingPayment(payment: PendingPayment, chosenCategoryId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.approvePendingPaymentToBudget(payment, chosenCategoryId)
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { "Added ${payment.merchant} (${FormatUtils.formatCents(payment.amountCents)}) to budget" },
                onFailure = { it.localizedMessage ?: "Failed to add payment to budget" }
            )
        }
    }

    fun approveAllPendingPayments() {
        val pending = (pendingPaymentsState.value as? UiState.Success)?.data.orEmpty()
        val categories = (categoriesState.value as? UiState.Success)?.data.orEmpty()
        val fallbackCategoryId = categories.firstOrNull()?.id.orEmpty()
        if (pending.isEmpty()) return
        if (fallbackCategoryId.isBlank()) {
            _statusBanner.value = "Create at least one budget category before adding payments"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.approveAllPendingPayments(pending, fallbackCategoryId)
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { count -> "Added $count bank payments to your budgets" },
                onFailure = { it.localizedMessage ?: "Failed to approve pending payments" }
            )
        }
    }

    fun dismissPendingPayment(paymentId: String) {
        viewModelScope.launch {
            val result = repository.dismissPendingPayment(paymentId)
            result.onFailure {
                _statusBanner.value = it.localizedMessage ?: "Failed to dismiss payment"
            }
        }
    }

    fun parseStatementContent(fileName: String, content: String): List<ParsedBankPayment> =
        BankStatementParser.parse(fileName, content)

    fun importParsedPayments(
        parsedPayments: List<ParsedBankPayment>,
        existingAccount: BankAccount?,
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType
    ) {
        if (parsedPayments.isEmpty()) {
            _statusBanner.value = "No outgoing bank payments found in that file"
            return
        }
        val categories = (categoriesState.value as? UiState.Success)?.data.orEmpty()
        val existingPendingIds = (pendingPaymentsState.value as? UiState.Success)?.data
            ?.map { it.externalPaymentId }?.filter { it.isNotBlank() }?.toSet().orEmpty()
        val existingTxnIds = (transactionsState.value as? UiState.Success)?.data
            ?.map { it.externalPaymentId }?.filter { it.isNotBlank() }?.toSet().orEmpty()

        viewModelScope.launch {
            _isBusy.value = true
            val result = if (existingAccount != null) {
                repository.importStatementToExistingAccount(
                    account = existingAccount,
                    parsedPayments = parsedPayments,
                    categories = categories,
                    existingPendingExternalIds = existingPendingIds,
                    existingTxnExternalIds = existingTxnIds
                )
            } else {
                repository.saveStatementBankAndQueuePayments(
                    institutionName = institutionName,
                    accountName = accountName,
                    accountMask = accountMask,
                    accountType = accountType,
                    parsedPayments = parsedPayments,
                    categories = categories,
                    existingPendingExternalIds = existingPendingIds,
                    existingTxnExternalIds = existingTxnIds
                )
            }
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { summary ->
                    if (summary.skippedDuplicatesCount > 0) {
                        "Read ${summary.addedToPendingCount} new payments (${summary.skippedDuplicatesCount} duplicates skipped)"
                    } else {
                        "Read ${summary.addedToPendingCount} payments into your review queue"
                    }
                },
                onFailure = { it.localizedMessage ?: "Failed to import bank statement" }
            )
        }
    }

    fun searchPlaidInstitutions(
        query: String,
        environment: PlaidEnvironment = PlaidEnvironment.SANDBOX
    ) {
        if (!PlaidCredentials.isConfigured()) {
            _plaidInstitutions.value = UiState.Error(
                "Plaid API credentials are not configured. Set PLAID_CLIENT_ID and PLAID_SECRET in the Secrets panel, or use Import CSV / OFX."
            )
            return
        }
        viewModelScope.launch {
            _plaidInstitutions.value = UiState.Loading
            val result = repository.fetchPlaidInstitutions(query, environment)
            _plaidInstitutions.value = result.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.localizedMessage ?: "Failed to load institutions") }
            )
        }
    }

    fun linkPlaidInstitution(
        institution: PlaidInstitution,
        environment: PlaidEnvironment = PlaidEnvironment.SANDBOX
    ) {
        val categories = (categoriesState.value as? UiState.Success)?.data.orEmpty()
        val existingPendingIds = (pendingPaymentsState.value as? UiState.Success)?.data
            ?.map { it.externalPaymentId }?.filter { it.isNotBlank() }?.toSet().orEmpty()
        val existingTxnIds = (transactionsState.value as? UiState.Success)?.data
            ?.map { it.externalPaymentId }?.filter { it.isNotBlank() }?.toSet().orEmpty()

        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.linkPlaidInstitutionAndSync(
                institution = institution,
                categories = categories,
                existingPendingExternalIds = existingPendingIds,
                existingTxnExternalIds = existingTxnIds,
                environment = environment
            )
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { summary ->
                    "Linked ${institution.name} and read ${summary.addedToPendingCount} payments"
                },
                onFailure = { it.localizedMessage ?: "Could not link ${institution.name}" }
            )
        }
    }

    fun syncPlaidAccount(
        account: BankAccount,
        environment: PlaidEnvironment = PlaidEnvironment.SANDBOX
    ) {
        val categories = (categoriesState.value as? UiState.Success)?.data.orEmpty()
        val existingPendingIds = (pendingPaymentsState.value as? UiState.Success)?.data
            ?.map { it.externalPaymentId }?.filter { it.isNotBlank() }?.toSet().orEmpty()
        val existingTxnIds = (transactionsState.value as? UiState.Success)?.data
            ?.map { it.externalPaymentId }?.filter { it.isNotBlank() }?.toSet().orEmpty()

        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.syncPlaidBankAccount(
                account = account,
                categories = categories,
                existingPendingExternalIds = existingPendingIds,
                existingTxnExternalIds = existingTxnIds,
                environment = environment
            )
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { summary ->
                    "Synced ${account.institutionName}: ${summary.addedToPendingCount} new payments"
                },
                onFailure = { it.localizedMessage ?: "Failed to sync ${account.institutionName}" }
            )
        }
    }

    fun unlinkBankAccount(account: BankAccount) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.unlinkBankAccount(account.id)
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { "Unlinked ${account.institutionName}" },
                onFailure = { it.localizedMessage ?: "Failed to unlink bank" }
            )
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
