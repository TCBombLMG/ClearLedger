package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.BudgetCoachSanitizer
import com.example.data.local.BudgetPreferencesSource
import com.example.data.local.InMemoryBudgetPreferences
import com.example.data.model.AccountType
import com.example.data.model.BankAccount
import com.example.data.model.BankSourceType
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetCycleUtils
import com.example.data.model.BudgetTransaction
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.model.PaymentDirection
import com.example.data.model.PendingPayment
import com.example.data.model.UiState
import com.example.data.parser.BankStatementParser
import com.example.data.parser.FormatUtils
import com.example.data.parser.ParsedBankPayment
import com.example.data.repository.BudgetRepository
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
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
import kotlinx.coroutines.withTimeout
import java.util.UUID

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
    val totalIncomeCents: Long = 0L,
    val categoryProgress: List<CategoryBudgetProgress>,
    val monthTransactions: List<BudgetTransaction>,
    val pendingPaymentsCount: Int,
    val pendingPaymentsTotalCents: Long,
    val resetDay: Int = BudgetCycleUtils.DEFAULT_RESET_DAY,
    val periodLabel: String = FormatUtils.formatMonthLabel(monthKey),
    val nextResetDateLabel: String = BudgetCycleUtils.formatNextResetDate(monthKey, resetDay),
    val daysUntilReset: Int? = BudgetCycleUtils.daysUntilReset(monthKey, resetDay)
) {
    val remainingCents: Long get() = totalBudgetCents - totalSpentCents
    val overallRatio: Float
        get() = if (totalBudgetCents > 0L) (totalSpentCents.toFloat() / totalBudgetCents.toFloat()) else 0f
}

data class CoachMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false
)

sealed interface CoachUiState {
    data object Idle : CoachUiState
    data object Loading : CoachUiState
    data class Streaming(val text: String) : CoachUiState
    data class Success(val text: String) : CoachUiState
    data class Error(val message: String) : CoachUiState
}

class BudgetViewModel(
    private val repository: BudgetRepository,
    private val preferencesSource: BudgetPreferencesSource = InMemoryBudgetPreferences()
) : ViewModel() {

    private val coachModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            systemInstruction = content {
                text(
                    "You are ClearLedger's privacy-first UK personal budgeting coach. " +
                        "Respond concisely in UK English using GBP (£). " +
                        "Never ask the user for personal details, bank account numbers, sort codes, card digits, or merchant statements. " +
                        "Give practical, actionable tips to save money and reduce spending based only on the anonymized category totals provided (or general UK money-saving strategies if no totals are shared)."
                )
            }
        )
    }

    val budgetResetDay: StateFlow<Int> = preferencesSource.budgetResetDay
        .map { BudgetCycleUtils.clampResetDay(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            emit(BudgetCycleUtils.DEFAULT_RESET_DAY)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = BudgetCycleUtils.DEFAULT_RESET_DAY
        )

    private val _selectedCycleOffset = MutableStateFlow(0)
    val selectedMonthKey: StateFlow<String> = combine(
        budgetResetDay,
        _selectedCycleOffset
    ) { resetDay, offset ->
        val currentCycleKey = BudgetCycleUtils.currentCycleKey(resetDay)
        FormatUtils.shiftMonthKey(currentCycleKey, offset)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = FormatUtils.currentMonthKey()
    )

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _sharedIncomingText = MutableStateFlow<String?>(null)
    val sharedIncomingText: StateFlow<String?> = _sharedIncomingText.asStateFlow()

    private val _coachMessages = MutableStateFlow<List<CoachMessage>>(emptyList())
    val coachMessages: StateFlow<List<CoachMessage>> = _coachMessages.asStateFlow()

    private val _coachUiState = MutableStateFlow<CoachUiState>(CoachUiState.Idle)
    val coachUiState: StateFlow<CoachUiState> = _coachUiState.asStateFlow()

    private val _shareAnonymizedTotals = MutableStateFlow(true)
    val shareAnonymizedTotals: StateFlow<Boolean> = _shareAnonymizedTotals.asStateFlow()

    val categoriesState: StateFlow<UiState<List<BudgetCategory>>> =
        repository.observeCategories().asUiState("Failed to load budget categories")

    val bankAccountsState: StateFlow<UiState<List<BankAccount>>> =
        repository.observeBankAccounts().asUiState("Failed to load linked banks")

    val pendingPaymentsState: StateFlow<UiState<List<PendingPayment>>> =
        repository.observePendingPayments().asUiState("Failed to load incoming payments")

    val transactionsState: StateFlow<UiState<List<BudgetTransaction>>> =
        repository.observeTransactions().asUiState("Failed to load transactions")

    val overviewState: StateFlow<UiState<BudgetOverview>> = combine(
        budgetResetDay,
        _selectedCycleOffset,
        categoriesState,
        transactionsState,
        pendingPaymentsState
    ) { resetDay, cycleOffset, catState, txnState, pendingState ->
        when {
            catState is UiState.Error -> UiState.Error(catState.message)
            txnState is UiState.Error -> UiState.Error(txnState.message)
            pendingState is UiState.Error -> UiState.Error(pendingState.message)
            catState is UiState.Success && txnState is UiState.Success && pendingState is UiState.Success -> {
                val baseCycleKey = BudgetCycleUtils.currentCycleKey(resetDay)
                val cycleKey = FormatUtils.shiftMonthKey(baseCycleKey, cycleOffset)
                val categories = catState.data
                val monthTransactions = txnState.data.filter {
                    BudgetCycleUtils.cycleKeyForMillis(it.transactionDateMillis, resetDay) == cycleKey
                }
                val monthExpenses = monthTransactions.filter { it.resolvedDirection == PaymentDirection.OUTGOING }
                val monthIncome = monthTransactions.filter { it.resolvedDirection == PaymentDirection.INCOMING }
                val spentByCategory = monthExpenses.groupBy { it.categoryId }
                val progress = categories.map { cat ->
                    val list = spentByCategory[cat.id].orEmpty()
                    CategoryBudgetProgress(
                        category = cat,
                        spentCents = list.sumOf { it.amountCents },
                        transactionCount = list.size
                    )
                }.sortedByDescending { it.spentCents }

                val totalBudget = categories.sumOf { it.monthlyLimitCents }
                val totalSpent = monthExpenses.sumOf { it.amountCents }
                val totalIncome = monthIncome.sumOf { it.amountCents }
                val pending = pendingState.data
                UiState.Success(
                    BudgetOverview(
                        monthKey = cycleKey,
                        totalBudgetCents = totalBudget,
                        totalSpentCents = totalSpent,
                        totalIncomeCents = totalIncome,
                        categoryProgress = progress,
                        monthTransactions = monthTransactions,
                        pendingPaymentsCount = pending.size,
                        pendingPaymentsTotalCents = pending.sumOf { it.amountCents },
                        resetDay = resetDay,
                        periodLabel = BudgetCycleUtils.formatPeriodLabel(cycleKey, resetDay),
                        nextResetDateLabel = BudgetCycleUtils.formatNextResetDate(cycleKey, resetDay),
                        daysUntilReset = BudgetCycleUtils.daysUntilReset(cycleKey, resetDay)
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

    fun showStatusMessage(message: String) {
        _statusBanner.value = message
    }

    fun consumeSharedIncomingText(text: String?) {
        val cleaned = text?.trim()?.takeIf { it.isNotEmpty() } ?: return
        _sharedIncomingText.value = cleaned
    }

    fun clearSharedIncomingText() {
        _sharedIncomingText.value = null
    }

    fun shiftMonth(deltaMonths: Int) {
        _selectedCycleOffset.value += deltaMonths
    }

    fun updateBudgetResetDay(day: Int) {
        val clamped = BudgetCycleUtils.clampResetDay(day)
        viewModelScope.launch {
            runCatching {
                preferencesSource.setBudgetResetDay(clamped)
            }.fold(
                onSuccess = {
                    _selectedCycleOffset.value = 0
                    val summary = if (clamped == 31) "the last day of each month" else "the ${BudgetCycleUtils.formatOrdinal(clamped)} of each month"
                    _statusBanner.value = "Monthly budget now resets on $summary"
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    _statusBanner.value = error.localizedMessage ?: "Could not save reset day"
                }
            )
        }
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
        direction: PaymentDirection = PaymentDirection.OUTGOING,
        note: String?
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.addManualTransaction(
                merchant = merchant,
                amountCents = amountCents,
                transactionDateMillis = dateMillis,
                categoryId = categoryId,
                direction = direction,
                note = note
            )
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = {
                    if (direction == PaymentDirection.INCOMING) {
                        "Recorded +${FormatUtils.formatCents(amountCents)} incoming payment"
                    } else {
                        "Added ${FormatUtils.formatCents(amountCents)} to budget"
                    }
                },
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
        direction: PaymentDirection = PaymentDirection.OUTGOING,
        note: String?
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateTransaction(
                transactionId, merchant, amountCents, dateMillis, categoryId, direction, note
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
                onSuccess = {
                    if (payment.resolvedDirection == PaymentDirection.INCOMING) {
                        "Recorded +${FormatUtils.formatCents(payment.amountCents)} from ${payment.merchant}"
                    } else {
                        "Added ${payment.merchant} (${FormatUtils.formatCents(payment.amountCents)}) to budget"
                    }
                },
                onFailure = { it.localizedMessage ?: "Failed to record payment" }
            )
        }
    }

    fun approveAllPendingPayments() {
        val pending = (pendingPaymentsState.value as? UiState.Success)?.data.orEmpty()
        val categories = (categoriesState.value as? UiState.Success)?.data.orEmpty()
        val fallbackCategoryId = categories.firstOrNull()?.id.orEmpty()
        if (pending.isEmpty()) return
        val hasOutgoing = pending.any { it.resolvedDirection == PaymentDirection.OUTGOING }
        if (hasOutgoing && fallbackCategoryId.isBlank()) {
            _statusBanner.value = "Create at least one budget category before adding outgoing payments"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.approveAllPendingPayments(pending, fallbackCategoryId)
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { count -> "Recorded $count bank payments" },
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

    fun linkNotificationBank(
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType,
        packageFilter: String?
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.linkNotificationBankAccount(
                institutionName = institutionName,
                accountName = accountName,
                accountMask = accountMask,
                accountType = accountType,
                packageFilter = packageFilter
            )
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { "Linked $institutionName for live payment alerts" },
                onFailure = { it.localizedMessage ?: "Could not link $institutionName" }
            )
        }
    }

    fun parseStatementContent(fileName: String, content: String): List<ParsedBankPayment> =
        BankStatementParser.parse(fileName, content)

    fun parseAlertOrStatementText(rawText: String, bankHint: String? = null): List<ParsedBankPayment> =
        BankStatementParser.parseAlertOrStatementText(rawText, bankHint)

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

    fun importAlertTextPayments(
        parsedPayments: List<ParsedBankPayment>,
        existingAccount: BankAccount?,
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType
    ) {
        if (parsedPayments.isEmpty()) {
            _statusBanner.value = "No outgoing payment details detected in that text"
            return
        }
        val categories = (categoriesState.value as? UiState.Success)?.data.orEmpty()
        val existingPendingIds = (pendingPaymentsState.value as? UiState.Success)?.data
            ?.map { it.externalPaymentId }?.filter { it.isNotBlank() }?.toSet().orEmpty()
        val existingTxnIds = (transactionsState.value as? UiState.Success)?.data
            ?.map { it.externalPaymentId }?.filter { it.isNotBlank() }?.toSet().orEmpty()

        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.queueAlertTextPayments(
                parsedPayments = parsedPayments,
                existingAccount = existingAccount,
                institutionName = institutionName,
                accountName = accountName,
                accountMask = accountMask,
                accountType = accountType,
                sourceType = BankSourceType.NOTIFICATION,
                categories = categories,
                existingPendingExternalIds = existingPendingIds,
                existingTxnExternalIds = existingTxnIds
            )
            _isBusy.value = false
            _statusBanner.value = result.fold(
                onSuccess = { summary ->
                    if (summary.skippedDuplicatesCount > 0) {
                        "Queued ${summary.addedToPendingCount} payments (${summary.skippedDuplicatesCount} duplicates skipped)"
                    } else {
                        "Queued ${summary.addedToPendingCount} bank alert payments for review"
                    }
                },
                onFailure = { it.localizedMessage ?: "Could not queue pasted payments" }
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

    fun setShareAnonymizedTotals(enabled: Boolean) {
        _shareAnonymizedTotals.value = enabled
    }

    fun clearCoachConversation() {
        _coachMessages.value = emptyList()
        _coachUiState.value = CoachUiState.Idle
    }

    fun askBudgetCoach(rawQuestion: String) {
        val sanitizedQuestion = BudgetCoachSanitizer.redactSensitiveDetails(rawQuestion)
        if (sanitizedQuestion.isBlank()) return
        if (_coachUiState.value is CoachUiState.Loading || _coachUiState.value is CoachUiState.Streaming) {
            return
        }

        val currentOverview = (overviewState.value as? UiState.Success)?.data
        val contextSummary = if (_shareAnonymizedTotals.value) {
            BudgetCoachSanitizer.buildAnonymizedBudgetSummary(currentOverview)
        } else {
            "User chose Strict Question-Only Mode: no spending or budget figures shared."
        }

        val userMessage = CoachMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = sanitizedQuestion
        )
        val assistantMsgId = UUID.randomUUID().toString()
        _coachMessages.value = _coachMessages.value + userMessage
        _coachUiState.value = CoachUiState.Loading

        val prompt = """
            Anonymized Local Budget Context:
            $contextSummary

            User Question:
            $sanitizedQuestion
        """.trimIndent()

        viewModelScope.launch {
            val accumulated = StringBuilder()
            try {
                withTimeout(AI_TIMEOUT_MILLIS) {
                    coachModel.generateContentStream(prompt).collect { chunk ->
                        val chunkText = chunk.text.orEmpty()
                        if (chunkText.isNotEmpty()) {
                            accumulated.append(chunkText)
                            val partial = accumulated.toString()
                            _coachUiState.value = CoachUiState.Streaming(partial)
                            upsertAssistantMessage(assistantMsgId, partial, isStreaming = true)
                        }
                    }
                }
                val finalResponse = accumulated.toString().trim()
                if (finalResponse.isNotEmpty()) {
                    upsertAssistantMessage(assistantMsgId, finalResponse, isStreaming = false)
                    _coachUiState.value = CoachUiState.Success(finalResponse)
                } else {
                    removeAssistantMessage(assistantMsgId)
                    _coachUiState.value = CoachUiState.Error("The AI Coach returned an empty response. Please try again.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI Coach generation timed out", e)
                if (accumulated.isNotBlank()) {
                    upsertAssistantMessage(assistantMsgId, accumulated.toString().trim(), isStreaming = false)
                }
                _coachUiState.value = CoachUiState.Error(
                    "Request timed out after 60 seconds. Check your connection and try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase AI Coach failed", e)
                removeAssistantMessage(assistantMsgId)
                _coachUiState.value = CoachUiState.Error(
                    e.localizedMessage ?: "Unable to reach the AI Coach right now."
                )
            }
        }
    }

    private fun upsertAssistantMessage(id: String, text: String, isStreaming: Boolean) {
        val current = _coachMessages.value
        val existingIdx = current.indexOfFirst { it.id == id }
        val updated = CoachMessage(id = id, isUser = false, text = text, isStreaming = isStreaming)
        _coachMessages.value = if (existingIdx >= 0) {
            current.toMutableList().apply { set(existingIdx, updated) }
        } else {
            current + updated
        }
    }

    private fun removeAssistantMessage(id: String) {
        _coachMessages.value = _coachMessages.value.filterNot { it.id == id }
    }

    private companion object {
        const val TAG = "BudgetViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val AI_TIMEOUT_MILLIS = 60_000L
    }
}
