package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.AccountType
import com.example.data.model.BankAccount
import com.example.data.model.BankSourceType
import com.example.data.model.BudgetCategory
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.model.PaymentDirection
import com.example.data.model.PendingPayment
import com.example.data.model.UiState
import com.example.data.parser.FormatUtils
import com.example.data.parser.ParsedBankPayment
import com.example.service.BankPaymentNotificationListener
import com.example.ui.components.BankStatementImportSheet
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.LinkBankAlertsSheet
import com.example.ui.components.PasteOrShareAlertSheet
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BankSyncScreen(
    bankAccountsState: UiState<List<BankAccount>>,
    pendingPaymentsState: UiState<List<PendingPayment>>,
    categories: List<BudgetCategory>,
    sharedIncomingText: String?,
    isBusy: Boolean,
    onConsumeSharedIncomingText: () -> Unit,
    onLinkNotificationBank: (
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType,
        packageFilter: String?
    ) -> Unit,
    onUnlinkBankAccount: (BankAccount) -> Unit,
    onParseStatement: (fileName: String, content: String) -> List<ParsedBankPayment>,
    onParseAlertText: (String, String?) -> List<ParsedBankPayment>,
    onConfirmStatementImport: (
        parsedPayments: List<ParsedBankPayment>,
        existingAccount: BankAccount?,
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType
    ) -> Unit,
    onConfirmAlertTextQueue: (
        parsedPayments: List<ParsedBankPayment>,
        existingAccount: BankAccount?,
        institutionName: String,
        accountName: String,
        accountMask: String,
        accountType: AccountType
    ) -> Unit,
    onUpdatePendingCategory: (paymentId: String, categoryId: String) -> Unit,
    onApprovePendingPayment: (PendingPayment, String) -> Unit,
    onApproveAllPending: () -> Unit,
    onDismissPendingPayment: (String) -> Unit,
    onShowStatusMessage: (String) -> Unit,
    onCreateCategoryHint: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var notificationAccessGranted by remember {
        mutableStateOf(BankPaymentNotificationListener.isNotificationAccessEnabled(context))
    }
    val listenerConnected by BankPaymentNotificationListener.isConnected.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationAccessGranted = BankPaymentNotificationListener.isNotificationAccessEnabled(context)
    }

    var showLinkBankAlertsSheet by remember { mutableStateOf(false) }
    var pasteSheetInitialText by remember { mutableStateOf<String?>(null) }
    var statementImportPayload by remember { mutableStateOf<Pair<String, List<ParsedBankPayment>>?>(null) }
    var statementReadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(sharedIncomingText) {
        if (!sharedIncomingText.isNullOrBlank()) {
            pasteSheetInitialText = sharedIncomingText
            onConsumeSharedIncomingText()
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        statementReadError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val fileName = resolveDisplayName(context.contentResolver, uri) ?: "statement.csv"
                    val text = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        .orEmpty()
                    fileName to onParseStatement(fileName, text)
                }
            }
            result.fold(
                onSuccess = { (name, payments) ->
                    if (payments.isEmpty()) {
                        statementReadError = "No debit payments detected in \"$name\". Verify the CSV has Date, Description, and Amount columns or is a valid OFX/QFX export."
                    } else {
                        statementImportPayload = name to payments
                    }
                },
                onFailure = {
                    statementReadError = it.localizedMessage ?: "Unable to read statement file"
                }
            )
        }
    }

    val openNotificationSettings: () -> Unit = {
        try {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (_: Exception) {
            onShowStatusMessage("Open Android Settings → Notifications → Notification access → ClearLedger")
        }
    }

    val scanActiveAlerts = {
        scope.launch {
            val res = BankPaymentNotificationListener.scanActiveNotificationsNow(context)
            res.fold(
                onSuccess = { count ->
                    onShowStatusMessage(
                        if (count > 0) "Read $count new payment alert(s) into review queue"
                        else "No unread bank payment alerts found in notification shade"
                    )
                },
                onFailure = { err ->
                    onShowStatusMessage(err.localizedMessage ?: "Enable Notification Access first")
                }
            )
        }
    }

    val accounts = (bankAccountsState as? UiState.Success)?.data.orEmpty()
    val pendingPayments = (pendingPaymentsState as? UiState.Success)?.data.orEmpty()
    val categoriesById = remember(categories) { categories.associateBy { it.id } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.img_bank_link_banner),
                        contentDescription = "Bank payment sync banner",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .clip(MaterialTheme.shapes.medium),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.bank_hero_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.bank_hero_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))

                    Button(
                        onClick = { showLinkBankAlertsSheet = true },
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("link_bank_alerts_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.bank_link_alerts))
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                openDocumentLauncher.launch(
                                    arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")
                                )
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("import_statement_button")
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.bank_import_statement),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { pasteSheetInitialText = "" },
                            enabled = !isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("paste_bank_text_button")
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.bank_paste_text),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (statementReadError != null) {
                        Spacer(Modifier.height(12.dp))
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = statementReadError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // On-Device Live Notification Reader Status Card
        item {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(
                    containerColor = if (notificationAccessGranted) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (notificationAccessGranted) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.NotificationsOff
                        },
                        contentDescription = null,
                        tint = if (notificationAccessGranted) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (notificationAccessGranted) {
                                if (listenerConnected) "Live Alert Reader Active" else "Notification Access Enabled"
                            } else {
                                "Turn On Live Bank Alert Reading"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = if (notificationAccessGranted) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Text(
                            text = if (notificationAccessGranted) {
                                "Both money received and outgoing payment alerts from linked bank apps are parsed on-device."
                            } else {
                                "Grant Notification Access so linked bank notifications for incoming and outgoing payments queue automatically."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (notificationAccessGranted) {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    if (notificationAccessGranted) {
                        FilledTonalButton(
                            onClick = { scanActiveAlerts() },
                            modifier = Modifier.testTag("scan_active_alerts_button")
                        ) {
                            Text("Scan")
                        }
                    } else {
                        Button(
                            onClick = openNotificationSettings,
                            modifier = Modifier.testTag("enable_notification_access_button")
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }
        }

        // Incoming Bank Payments Queue
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${stringResource(R.string.bank_pending_header)} (${pendingPayments.size})",
                    style = MaterialTheme.typography.titleLarge
                )
                val canAddAll = pendingPayments.size > 1 &&
                    (categories.isNotEmpty() || pendingPayments.all { it.resolvedDirection == PaymentDirection.INCOMING })
                if (canAddAll) {
                    TextButton(
                        onClick = onApproveAllPending,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("approve_all_pending_button")
                    ) {
                        Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add All")
                    }
                }
            }
        }

        if (pendingPaymentsState is UiState.Loading) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (pendingPayments.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "No unread bank payments",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Payments read from bank app notifications, pasted SMS alerts, or CSV/OFX statements appear here so you can confirm their category and add them to your budget.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(pendingPayments, key = { it.id }) { payment ->
                PendingPaymentReviewCard(
                    payment = payment,
                    categories = categories,
                    categoriesById = categoriesById,
                    isBusy = isBusy,
                    onSelectCategory = { catId -> onUpdatePendingCategory(payment.id, catId) },
                    onAddToBudget = { catId -> onApprovePendingPayment(payment, catId) },
                    onDismiss = { onDismissPendingPayment(payment.id) },
                    onCreateCategoryHint = onCreateCategoryHint
                )
            }
        }

        // Linked Bank Accounts Section
        item {
            Text(
                text = "${stringResource(R.string.bank_accounts_header)} (${accounts.size})",
                style = MaterialTheme.typography.titleLarge
            )
        }

        if (accounts.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No bank accounts linked yet. Tap Link Bank Alerts above or import a CSV/OFX statement to start reading payments for free.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            items(accounts, key = { it.id }) { account ->
                LinkedBankAccountCard(
                    account = account,
                    isBusy = isBusy,
                    onSync = {
                        if (account.resolvedSourceType == BankSourceType.NOTIFICATION) {
                            if (notificationAccessGranted) {
                                scanActiveAlerts()
                            } else {
                                openNotificationSettings()
                            }
                        } else {
                            openDocumentLauncher.launch(
                                arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")
                            )
                        }
                    },
                    onUnlink = { onUnlinkBankAccount(account) }
                )
            }
        }
    }

    if (showLinkBankAlertsSheet) {
        LinkBankAlertsSheet(
            isBusy = isBusy,
            onConfirmLink = { instName, accName, accMask, accType, pkgFilter ->
                showLinkBankAlertsSheet = false
                onLinkNotificationBank(instName, accName, accMask, accType, pkgFilter)
            },
            onDismiss = { showLinkBankAlertsSheet = false }
        )
    }

    pasteSheetInitialText?.let { initialText ->
        PasteOrShareAlertSheet(
            initialText = initialText,
            existingAccounts = accounts,
            onParseAlertText = onParseAlertText,
            onDismiss = { pasteSheetInitialText = null },
            onConfirmQueue = { parsed, existingAcc, instName, accName, accMask, accType ->
                pasteSheetInitialText = null
                onConfirmAlertTextQueue(parsed, existingAcc, instName, accName, accMask, accType)
            }
        )
    }

    statementImportPayload?.let { (fileName, parsed) ->
        BankStatementImportSheet(
            fileName = fileName,
            parsedPayments = parsed,
            existingAccounts = accounts,
            onDismiss = { statementImportPayload = null },
            onConfirmImport = { existingAcc, instName, accName, accMask, accType ->
                statementImportPayload = null
                onConfirmStatementImport(parsed, existingAcc, instName, accName, accMask, accType)
            }
        )
    }
}

@Composable
private fun PendingPaymentReviewCard(
    payment: PendingPayment,
    categories: List<BudgetCategory>,
    categoriesById: Map<String, BudgetCategory>,
    isBusy: Boolean,
    onSelectCategory: (String) -> Unit,
    onAddToBudget: (String) -> Unit,
    onDismiss: () -> Unit,
    onCreateCategoryHint: () -> Unit
) {
    val isIncoming = payment.resolvedDirection == PaymentDirection.INCOMING
    var selectedCategoryId by remember(payment.id, payment.suggestedCategoryId, categories, isIncoming) {
        mutableStateOf(
            if (isIncoming) {
                payment.suggestedCategoryId.takeIf { categoriesById.containsKey(it) }.orEmpty()
            } else {
                payment.suggestedCategoryId.takeIf { categoriesById.containsKey(it) }
                    ?: categories.firstOrNull()?.id.orEmpty()
            }
        )
    }
    var dropdownExpanded by remember { mutableStateOf(false) }
    val selectedCategory = categoriesById[selectedCategoryId]

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pending_payment_card_${payment.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CategoryIconBadge(
                    icon = selectedCategory?.resolvedIcon ?: CategoryIcon.BANK,
                    color = if (isIncoming && selectedCategory == null) CategoryColor.EMERALD else (selectedCategory?.resolvedColor ?: CategoryColor.SLATE),
                    sizeDp = 42
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = payment.merchant,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = androidx.compose.foundation.shape.CircleShape,
                            color = if (isIncoming) CategoryColor.EMERALD.container else MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = payment.resolvedDirection.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isIncoming) CategoryColor.EMERALD.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "${FormatUtils.formatDate(payment.paymentDateMillis)} • ${payment.bankAccountLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = (if (isIncoming) "+" else "-") + FormatUtils.formatCents(payment.amountCents),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (isIncoming) CategoryColor.EMERALD.accent else MaterialTheme.colorScheme.onSurface
                )
            }

            if (!payment.note.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = payment.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (categories.isEmpty() && !isIncoming) {
                    OutlinedButton(
                        onClick = onCreateCategoryHint,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Create Category First")
                    }
                } else {
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { dropdownExpanded = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(
                                text = selectedCategory?.name
                                    ?: if (isIncoming) "Money In (No Category)" else "Choose Category",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Select category"
                            )
                        }
                        DropdownMenu(
                            expanded = dropdownExpanded,
                            onDismissRequest = { dropdownExpanded = false }
                        ) {
                            if (isIncoming) {
                                DropdownMenuItem(
                                    text = { Text("Money In (No Category)") },
                                    onClick = {
                                        selectedCategoryId = ""
                                        dropdownExpanded = false
                                        onSelectCategory("")
                                    }
                                )
                            }
                            categories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat.name) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = cat.resolvedIcon.icon,
                                            contentDescription = null,
                                            tint = cat.resolvedColor.accent
                                        )
                                    },
                                    onClick = {
                                        selectedCategoryId = cat.id
                                        dropdownExpanded = false
                                        onSelectCategory(cat.id)
                                    }
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { onAddToBudget(selectedCategoryId) },
                        enabled = !isBusy && (isIncoming || selectedCategoryId.isNotBlank()),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("approve_pending_button_${payment.id}")
                    ) {
                        Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isIncoming) "Record" else "Add")
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss pending payment",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun LinkedBankAccountCard(
    account: BankAccount,
    isBusy: Boolean,
    onSync: () -> Unit,
    onUnlink: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (account.resolvedSourceType == BankSourceType.NOTIFICATION) {
                            Icons.Rounded.NotificationsActive
                        } else {
                            Icons.Rounded.AccountBalance
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = account.displayLabel,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val syncedText = account.lastSyncedAtMillis?.let {
                    "Synced ${FormatUtils.formatShortDate(it)}"
                } ?: account.resolvedSourceType.label
                Text(
                    text = "${account.resolvedAccountType.label} • $syncedText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onSync,
                enabled = !isBusy,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = "Read payments from ${account.institutionName}",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = onUnlink,
                enabled = !isBusy,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Unlink ${account.institutionName}",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun resolveDisplayName(
    contentResolver: android.content.ContentResolver,
    uri: Uri
): String? {
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) return cursor.getString(idx)
        }
    }
    return uri.lastPathSegment
}
