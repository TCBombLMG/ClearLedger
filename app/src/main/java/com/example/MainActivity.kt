package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.DataStoreBudgetPreferences
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetTransaction
import com.example.data.model.UiState
import com.example.data.repository.BudgetRepository
import com.example.security.configureAppCheck
import com.example.ui.components.AddOrEditCategorySheet
import com.example.ui.components.AddOrEditTransactionSheet
import com.example.ui.components.BudgetResetSettingSheet
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.BankSyncScreen
import com.example.ui.screens.CategoriesScreen
import com.example.ui.screens.CoachScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.theme.ClearLedgerTheme
import com.example.ui.viewmodel.BudgetViewModel
import kotlinx.coroutines.launch

enum class MainTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    OVERVIEW(
        labelRes = R.string.nav_overview,
        selectedIcon = Icons.Rounded.PieChart,
        unselectedIcon = Icons.Outlined.PieChart,
        testTag = "nav_overview"
    ),
    BANK_SYNC(
        labelRes = R.string.nav_bank_sync,
        selectedIcon = Icons.Rounded.AccountBalance,
        unselectedIcon = Icons.Outlined.AccountBalance,
        testTag = "nav_bank_sync"
    ),
    CATEGORIES(
        labelRes = R.string.nav_categories,
        selectedIcon = Icons.Rounded.Category,
        unselectedIcon = Icons.Outlined.Category,
        testTag = "nav_categories"
    ),
    ACTIVITY(
        labelRes = R.string.nav_activity,
        selectedIcon = Icons.AutoMirrored.Rounded.ReceiptLong,
        unselectedIcon = Icons.AutoMirrored.Outlined.ReceiptLong,
        testTag = "nav_activity"
    ),
    COACH(
        labelRes = R.string.nav_coach,
        selectedIcon = Icons.Rounded.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_coach"
    )
}

class MainActivity : ComponentActivity() {
    private val sharedIntentTextState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        extractSharedText(intent)?.let { sharedIntentTextState.value = it }
        setContent {
            ClearLedgerTheme {
                ClearLedgerMainShell(
                    incomingSharedText = sharedIntentTextState.value,
                    onConsumedActivityIntent = { sharedIntentTextState.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedText(intent)?.let { sharedIntentTextState.value = it }
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            return intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }
        }
        return null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClearLedgerMainShell(
    incomingSharedText: String? = null,
    onConsumedActivityIntent: () -> Unit = {}
) {
    val budgetViewModel: BudgetViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                BudgetViewModel(
                    repository = BudgetRepository(app),
                    preferencesSource = DataStoreBudgetPreferences(app)
                )
            }
        }
    )

    val categoriesState by budgetViewModel.categoriesState.collectAsStateWithLifecycle()
    val bankAccountsState by budgetViewModel.bankAccountsState.collectAsStateWithLifecycle()
    val pendingPaymentsState by budgetViewModel.pendingPaymentsState.collectAsStateWithLifecycle()
    val transactionsState by budgetViewModel.transactionsState.collectAsStateWithLifecycle()
    val overviewState by budgetViewModel.overviewState.collectAsStateWithLifecycle()
    val budgetResetDay by budgetViewModel.budgetResetDay.collectAsStateWithLifecycle()
    val sharedIncomingText by budgetViewModel.sharedIncomingText.collectAsStateWithLifecycle()
    val isBusy by budgetViewModel.isBusy.collectAsStateWithLifecycle()
    val statusBanner by budgetViewModel.statusBanner.collectAsStateWithLifecycle()
    val coachMessages by budgetViewModel.coachMessages.collectAsStateWithLifecycle()
    val coachUiState by budgetViewModel.coachUiState.collectAsStateWithLifecycle()
    val shareAnonymizedTotals by budgetViewModel.shareAnonymizedTotals.collectAsStateWithLifecycle()

    val categories = (categoriesState as? UiState.Success)?.data.orEmpty()
    val categoriesMap = remember(categories) { categories.associateBy { it.id } }
    val pendingCount = (pendingPaymentsState as? UiState.Success)?.data?.size ?: 0

    var activeTab by remember { mutableStateOf(MainTab.OVERVIEW) }
    var activityCategoryFilter by remember { mutableStateOf<String?>(null) }

    var showTransactionSheet by remember { mutableStateOf(false) }
    var editingTransaction by remember { mutableStateOf<BudgetTransaction?>(null) }

    var showCategorySheet by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<BudgetCategory?>(null) }
    var showResetSettingsSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()

    LaunchedEffect(incomingSharedText) {
        if (!incomingSharedText.isNullOrBlank()) {
            budgetViewModel.consumeSharedIncomingText(incomingSharedText)
            activeTab = MainTab.BANK_SYNC
            onConsumedActivityIntent()
        }
    }

    LaunchedEffect(statusBanner) {
        val message = statusBanner ?: return@LaunchedEffect
        snackbarScope.launch {
            snackbarHostState.showSnackbar(message)
        }
        budgetViewModel.clearStatusBanner()
    }

    BackHandler(enabled = activeTab != MainTab.OVERVIEW) {
        activeTab = MainTab.OVERVIEW
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 680.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "On-device",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        IconButton(
                            onClick = { showResetSettingsSheet = true },
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("budget_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Monthly budget reset settings",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar {
                        MainTab.entries.forEach { tab ->
                            val selected = tab == activeTab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        pendingCount = pendingCount
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (activeTab == MainTab.OVERVIEW || activeTab == MainTab.ACTIVITY) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            if (categories.isEmpty()) {
                                editingCategory = null
                                showCategorySheet = true
                            } else {
                                editingTransaction = null
                                showTransactionSheet = true
                            }
                        },
                        icon = {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                        },
                        text = {
                            Text(
                                if (categories.isEmpty()) "New Category"
                                else stringResource(R.string.action_add_payment)
                            )
                        },
                        modifier = Modifier.testTag("primary_fab")
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        MainTab.entries.forEach { tab ->
                            val selected = tab == activeTab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        pendingCount = pendingCount
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(modifier = Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                        when (activeTab) {
                            MainTab.OVERVIEW -> OverviewScreen(
                                overviewState = overviewState,
                                categoriesMap = categoriesMap,
                                onShiftMonth = budgetViewModel::shiftMonth,
                                onNavigateToBankSync = { activeTab = MainTab.BANK_SYNC },
                                onNavigateToCategories = { activeTab = MainTab.CATEGORIES },
                                onNavigateToActivity = { catId ->
                                    activityCategoryFilter = catId
                                    activeTab = MainTab.ACTIVITY
                                },
                                onNavigateToCoach = { activeTab = MainTab.COACH },
                                onAddStarterCategories = budgetViewModel::addStarterCategories,
                                onAddManualPayment = {
                                    if (categories.isEmpty()) {
                                        editingCategory = null
                                        showCategorySheet = true
                                    } else {
                                        editingTransaction = null
                                        showTransactionSheet = true
                                    }
                                },
                                onEditTransaction = { txn ->
                                    editingTransaction = txn
                                    showTransactionSheet = true
                                },
                                onOpenResetSettings = { showResetSettingsSheet = true }
                            )
                            MainTab.BANK_SYNC -> BankSyncScreen(
                                bankAccountsState = bankAccountsState,
                                pendingPaymentsState = pendingPaymentsState,
                                categories = categories,
                                sharedIncomingText = sharedIncomingText,
                                isBusy = isBusy,
                                onConsumeSharedIncomingText = budgetViewModel::clearSharedIncomingText,
                                onLinkNotificationBank = budgetViewModel::linkNotificationBank,
                                onUnlinkBankAccount = budgetViewModel::unlinkBankAccount,
                                onParseStatement = budgetViewModel::parseStatementContent,
                                onParseAlertText = budgetViewModel::parseAlertOrStatementText,
                                onConfirmStatementImport = budgetViewModel::importParsedPayments,
                                onConfirmAlertTextQueue = budgetViewModel::importAlertTextPayments,
                                onUpdatePendingCategory = budgetViewModel::updatePendingPaymentCategory,
                                onApprovePendingPayment = budgetViewModel::approvePendingPayment,
                                onApproveAllPending = budgetViewModel::approveAllPendingPayments,
                                onDismissPendingPayment = budgetViewModel::dismissPendingPayment,
                                onShowStatusMessage = budgetViewModel::showStatusMessage,
                                onCreateCategoryHint = { activeTab = MainTab.CATEGORIES }
                            )
                            MainTab.CATEGORIES -> CategoriesScreen(
                                categoriesState = categoriesState,
                                overviewState = overviewState,
                                budgetResetDay = budgetResetDay,
                                onNewCategory = {
                                    editingCategory = null
                                    showCategorySheet = true
                                },
                                onEditCategory = { cat ->
                                    editingCategory = cat
                                    showCategorySheet = true
                                },
                                onAddStarterCategories = budgetViewModel::addStarterCategories,
                                onOpenResetSettings = { showResetSettingsSheet = true }
                            )
                            MainTab.ACTIVITY -> ActivityScreen(
                                transactionsState = transactionsState,
                                categories = categories,
                                selectedCategoryFilter = activityCategoryFilter,
                                onSelectCategoryFilter = { activityCategoryFilter = it },
                                onEditTransaction = { txn ->
                                    editingTransaction = txn
                                    showTransactionSheet = true
                                }
                            )
                            MainTab.COACH -> CoachScreen(
                                overviewState = overviewState,
                                messages = coachMessages,
                                coachState = coachUiState,
                                shareAnonymizedTotals = shareAnonymizedTotals,
                                onToggleShareTotals = budgetViewModel::setShareAnonymizedTotals,
                                onAskQuestion = budgetViewModel::askBudgetCoach,
                                onClearConversation = budgetViewModel::clearCoachConversation
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCategorySheet) {
        val current = editingCategory
        AddOrEditCategorySheet(
            existingCategory = current,
            onDismiss = { showCategorySheet = false },
            onSave = { name, limitCents, icon, color ->
                showCategorySheet = false
                if (current == null) {
                    budgetViewModel.createCategory(name, limitCents, icon, color)
                } else {
                    budgetViewModel.updateCategory(current.id, name, limitCents, icon, color)
                }
            },
            onDelete = current?.let { cat ->
                {
                    showCategorySheet = false
                    budgetViewModel.deleteCategory(cat.id, cat.name)
                }
            }
        )
    }

    if (showTransactionSheet) {
        val current = editingTransaction
        AddOrEditTransactionSheet(
            categories = categories,
            existingTransaction = current,
            initialCategoryId = activityCategoryFilter,
            onDismiss = { showTransactionSheet = false },
            onSave = { merchant, amountCents, dateMillis, categoryId, direction, note ->
                showTransactionSheet = false
                if (current == null) {
                    budgetViewModel.addManualTransaction(
                        merchant = merchant,
                        amountCents = amountCents,
                        dateMillis = dateMillis,
                        categoryId = categoryId,
                        direction = direction,
                        note = note
                    )
                } else {
                    budgetViewModel.updateTransaction(
                        transactionId = current.id,
                        merchant = merchant,
                        amountCents = amountCents,
                        dateMillis = dateMillis,
                        categoryId = categoryId,
                        direction = direction,
                        note = note
                    )
                }
            },
            onDelete = current?.let { txn ->
                {
                    showTransactionSheet = false
                    budgetViewModel.deleteTransaction(txn.id)
                }
            }
        )
    }

    if (showResetSettingsSheet) {
        BudgetResetSettingSheet(
            currentResetDay = budgetResetDay,
            onDismiss = { showResetSettingsSheet = false },
            onSaveResetDay = { selectedDay ->
                showResetSettingsSheet = false
                budgetViewModel.updateBudgetResetDay(selectedDay)
            }
        )
    }
}

@Composable
private fun TabIconWithBadge(
    tab: MainTab,
    selected: Boolean,
    pendingCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == MainTab.BANK_SYNC && pendingCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(if (pendingCount > 99) "99+" else pendingCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
        }
    } else {
        Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
    }
}
