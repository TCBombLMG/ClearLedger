package com.example.service

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.example.data.local.ClearLedgerDao
import com.example.data.local.ClearLedgerDatabase
import com.example.data.local.PendingPaymentEntity
import com.example.data.model.BankAccount
import com.example.data.model.BankSourceType
import com.example.data.model.KnownBankPresets
import com.example.data.parser.BankStatementParser
import com.example.data.parser.CategoryAutoMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.UUID

class BankPaymentNotificationListener : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = WeakReference(this)
        _isConnected.value = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        serviceScope.launch {
            processStatusBarNotifications(listOf(sbn))
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        _isConnected.value = false
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        serviceScope.cancel()
    }

    private suspend fun processStatusBarNotifications(notifications: List<StatusBarNotification>): Int {
        if (notifications.isEmpty()) return 0
        return processingMutex.withLock {
            val dao: ClearLedgerDao = ClearLedgerDatabase.getInstance(applicationContext).clearLedgerDao()
            val linkedNotificationAccounts = dao.observeBankAccounts().first()
                .map { it.toDomain() }
                .filter { it.resolvedSourceType == BankSourceType.NOTIFICATION }

            if (linkedNotificationAccounts.isEmpty()) return@withLock 0

            val categories = dao.observeCategories().first().map { it.toDomain() }
            val existingPendingIds = dao.observePendingPayments().first()
                .map { it.externalPaymentId }
                .filter { it.isNotBlank() }
                .toMutableSet()
            val existingTxnIds = dao.observeTransactions().first()
                .map { it.externalPaymentId }
                .filter { it.isNotBlank() }
                .toSet()

            val toInsert = mutableListOf<PendingPaymentEntity>()
            val syncedAccountIds = mutableSetOf<String>()

            for (sbn in notifications) {
                val pkg = sbn.packageName.orEmpty()
                if (pkg.isBlank() || pkg == applicationContext.packageName || pkg in IGNORED_PACKAGES) {
                    continue
                }
                val extras = sbn.notification?.extras ?: continue
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
                val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
                val body = bigText?.takeIf { it.isNotEmpty() }
                    ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
                    ?: continue

                val parsed = BankStatementParser.parseBankAlertText(
                    title = title,
                    body = body,
                    timestampMillis = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
                ) ?: continue

                if (parsed.externalPaymentId in existingPendingIds || parsed.externalPaymentId in existingTxnIds) {
                    continue
                }

                val matchedAccount = matchLinkedAccount(
                    accounts = linkedNotificationAccounts,
                    packageName = pkg,
                    title = title.orEmpty(),
                    body = body,
                    cardMask = parsed.cardMask
                ) ?: continue

                val suggestedCategoryId = CategoryAutoMatcher.suggestCategoryId(
                    merchant = parsed.merchant,
                    hintCategory = parsed.note,
                    categories = categories
                )

                val now = System.currentTimeMillis()
                existingPendingIds += parsed.externalPaymentId
                syncedAccountIds += matchedAccount.id
                toInsert += PendingPaymentEntity(
                    id = UUID.randomUUID().toString(),
                    merchant = parsed.merchant.take(120),
                    amountCents = parsed.amountCents,
                    paymentDateMillis = parsed.paymentDateMillis,
                    suggestedCategoryId = suggestedCategoryId,
                    bankAccountId = matchedAccount.id,
                    bankAccountLabel = matchedAccount.displayLabel.take(80),
                    sourceType = BankSourceType.NOTIFICATION.name,
                    externalPaymentId = parsed.externalPaymentId.take(160),
                    note = parsed.note?.take(200),
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            }

            if (toInsert.isNotEmpty()) {
                dao.insertPendingPayments(toInsert)
                val now = System.currentTimeMillis()
                syncedAccountIds.forEach { accId ->
                    dao.updateBankAccountSyncTime(accId, now)
                }
            }
            toInsert.size
        }
    }

    private fun matchLinkedAccount(
        accounts: List<BankAccount>,
        packageName: String,
        title: String,
        body: String,
        cardMask: String?
    ): BankAccount? {
        val haystack = "$title $body $packageName".lowercase(Locale.UK)

        // 1. Exact card last-4 mask match if both notification and linked account specify it
        if (!cardMask.isNullOrBlank()) {
            accounts.firstOrNull { acc ->
                acc.accountMask.isNotBlank() && acc.accountMask == cardMask
            }?.let { return it }
        }

        // 2. Exact Android package filter match
        accounts.firstOrNull { acc ->
            val pkgFilter = acc.externalAccountId?.trim().orEmpty()
            pkgFilter.isNotEmpty() && pkgFilter.equals(packageName, ignoreCase = true)
        }?.let { return it }

        // 3. Preset package or institution keyword match
        for (acc in accounts) {
            val instLower = acc.institutionName.lowercase(Locale.UK)
            if (instLower.isNotBlank() && haystack.contains(instLower)) {
                return acc
            }
            val preset = KnownBankPresets.presets.firstOrNull {
                it.institutionName.equals(acc.institutionName, ignoreCase = true)
            }
            if (preset != null) {
                if (preset.packageIds.any { it.equals(packageName, ignoreCase = true) }) {
                    return acc
                }
                if (preset.keywords.any { haystack.contains(it) }) {
                    return acc
                }
            }
        }
        return null
    }

    companion object {
        private val IGNORED_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings"
        )

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val processingMutex = Mutex()

        @Volatile
        private var activeInstance: WeakReference<BankPaymentNotificationListener>? = null

        fun isNotificationAccessEnabled(context: Context): Boolean {
            return NotificationManagerCompat
                .getEnabledListenerPackages(context.applicationContext)
                .contains(context.applicationContext.packageName)
        }

        suspend fun scanActiveNotificationsNow(context: Context): Result<Int> {
            if (!isNotificationAccessEnabled(context)) {
                return Result.failure(
                    IllegalStateException("Enable Notification Access for ClearLedger in Android Settings first.")
                )
            }
            val listener = activeInstance?.get()
                ?: return Result.failure(
                    IllegalStateException("Notification listener is warming up. Toggle Notification Access off and on if alerts do not appear.")
                )
            return withContext(Dispatchers.IO) {
                runCatching {
                    val active = listener.activeNotifications?.toList().orEmpty()
                    listener.processStatusBarNotifications(active)
                }
            }
        }
    }
}
