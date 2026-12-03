package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.LocalBudgetAnalyzer
import com.example.data.model.CategoryColor
import com.example.data.model.UiState
import com.example.data.parser.FormatUtils
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.viewmodel.BudgetOverview
import com.example.ui.viewmodel.CoachMessage

private val SuggestedLocalQuestions = listOf(
    "How do I save more this cycle?",
    "Where can I reduce spending?",
    "Am I on track or over budget?",
    "What's my daily safe spend?"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoachScreen(
    overviewState: UiState<BudgetOverview>,
    messages: List<CoachMessage>,
    localCategoryCount: Int,
    localTransactionCount: Int,
    localBankCount: Int,
    onAskQuestion: (String) -> Unit,
    onClearConversation: () -> Unit,
    onEraseAllLocalData: () -> Unit,
    modifier: Modifier = Modifier
) {
    var questionInput by remember { mutableStateOf("") }
    var showDataDetails by remember { mutableStateOf(false) }
    var showEraseDialog by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val overview = (overviewState as? UiState.Success)?.data
    val localReport = remember(overview) { LocalBudgetAnalyzer.buildReport(overview) }
    val activeCategories = remember(overview) {
        overview?.categoryProgress?.filter { it.spentCents > 0L }.orEmpty()
    }
    var selectedSimulatorCategoryId by remember(activeCategories) {
        mutableStateOf(activeCategories.firstOrNull()?.category?.id)
    }
    var cutPercent by remember { mutableIntStateOf(20) }

    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex + 2)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OnDevicePrivacyVaultCard(
                    categoryCount = localCategoryCount,
                    transactionCount = localTransactionCount,
                    pendingCount = overview?.pendingPaymentsCount ?: 0,
                    bankCount = localBankCount,
                    showDetails = showDataDetails,
                    hasMessages = messages.isNotEmpty(),
                    onToggleDetails = { showDataDetails = !showDataDetails },
                    onClearConversation = onClearConversation,
                    onRequestErase = { showEraseDialog = true }
                )
            }

            if (activeCategories.isNotEmpty()) {
                item {
                    LocalSavingSimulatorCard(
                        activeCategories = activeCategories,
                        selectedCategoryId = selectedSimulatorCategoryId ?: activeCategories.first().category.id,
                        cutPercent = cutPercent,
                        dailySafeSpendCents = localReport.dailySafeSpendCents,
                        daysUntilReset = overview?.daysUntilReset,
                        onSelectCategory = { selectedSimulatorCategoryId = it },
                        onSelectPercent = { cutPercent = it }
                    )
                }
            }

            if (messages.isEmpty()) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoGraph,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.coach_prompt_header),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.coach_prompt_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SuggestedLocalQuestions.forEach { prompt ->
                                    AssistChip(
                                        onClick = { onAskQuestion(prompt) },
                                        label = { Text(prompt) }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    CoachMessageBubble(message = msg)
                }
            }
        }

        HorizontalDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = questionInput,
                onValueChange = { if (it.length <= 500) questionInput = it },
                placeholder = { Text("Ask offline: how do I save or cut spending?") },
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        val trimmed = questionInput.trim()
                        if (trimmed.isNotEmpty()) {
                            questionInput = ""
                            onAskQuestion(trimmed)
                        }
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("coach_question_input")
            )
            FilledIconButton(
                onClick = {
                    val trimmed = questionInput.trim()
                    if (trimmed.isNotEmpty()) {
                        questionInput = ""
                        onAskQuestion(trimmed)
                    }
                },
                enabled = questionInput.trim().isNotEmpty(),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("coach_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Run offline budget analysis"
                )
            }
        }
    }

    if (showEraseDialog) {
        AlertDialog(
            onDismissRequest = { showEraseDialog = false },
            title = { Text("Erase all local data?") },
            text = {
                Text(
                    "This permanently deletes all categories, payments, pending bank alerts, linked accounts, and preferences stored on this device. Nothing is backed up to any server."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEraseDialog = false
                        onEraseAllLocalData()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("confirm_erase_local_data_button")
                ) {
                    Text("Erase Everything")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEraseDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnDevicePrivacyVaultCard(
    categoryCount: Int,
    transactionCount: Int,
    pendingCount: Int,
    bankCount: Int,
    showDetails: Boolean,
    hasMessages: Boolean,
    onToggleDetails: () -> Unit,
    onClearConversation: () -> Unit,
    onRequestErase: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.coach_privacy_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = stringResource(R.string.coach_privacy_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
                if (hasMessages) {
                    TextButton(
                        onClick = onClearConversation,
                        modifier = Modifier.testTag("clear_coach_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear analysis",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PrivacyGuaranteePill(icon = Icons.Rounded.CloudOff, label = "No Internet Permission")
                PrivacyGuaranteePill(icon = Icons.Rounded.PhoneAndroid, label = "On-Device SQLite")
                PrivacyGuaranteePill(icon = Icons.Rounded.Lock, label = "Cloud Backup Off")
            }

            Spacer(Modifier.height(6.dp))

            TextButton(
                onClick = onToggleDetails,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                modifier = Modifier.testTag("toggle_privacy_preview_button")
            ) {
                Icon(
                    imageVector = if (showDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (showDetails) "Hide local storage controls" else "Manage on-device storage")
            }

            AnimatedVisibility(visible = showDetails) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Stored only in local app storage: $categoryCount categories • $transactionCount payments • $pendingCount pending alerts • $bankCount linked banks.",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onRequestErase,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("erase_local_data_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Erase All Local Data")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyGuaranteePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalSavingSimulatorCard(
    activeCategories: List<com.example.ui.viewmodel.CategoryBudgetProgress>,
    selectedCategoryId: String,
    cutPercent: Int,
    dailySafeSpendCents: Long?,
    daysUntilReset: Int?,
    onSelectCategory: (String) -> Unit,
    onSelectPercent: (Int) -> Unit
) {
    val selected = activeCategories.firstOrNull { it.category.id == selectedCategoryId }
        ?: activeCategories.first()
    val (monthlySaved, yearlySaved) = LocalBudgetAnalyzer.simulateCutbackCents(
        categorySpentCents = selected.spentCents,
        percentCut = cutPercent
    )

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Savings,
                    contentDescription = null,
                    tint = CategoryColor.EMERALD.accent
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Local Saving Simulator",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            if (dailySafeSpendCents != null && daysUntilReset != null && dailySafeSpendCents >= 0L) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Safe daily pace: ${FormatUtils.formatCents(dailySafeSpendCents)}/day for the next $daysUntilReset day(s).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                activeCategories.take(5).forEach { item ->
                    FilterChip(
                        selected = item.category.id == selected.category.id,
                        onClick = { onSelectCategory(item.category.id) },
                        label = { Text(item.category.name) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 20, 30).forEach { pct ->
                    FilterChip(
                        selected = cutPercent == pct,
                        onClick = { onSelectPercent(pct) },
                        label = { Text("-$pct%") }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = CategoryColor.EMERALD.container.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Cutting ${selected.category.name} (${FormatUtils.formatCents(selected.spentCents)}) by $cutPercent% saves ${FormatUtils.formatCents(monthlySaved)}/cycle (${FormatUtils.formatCents(yearlySaved)}/year).",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Medium
                    ),
                    color = CategoryColor.EMERALD.accent,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun CoachMessageBubble(message: CoachMessage) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (message.isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (message.isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            modifier = Modifier.widthIn(max = 560.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = if (message.isUser) "You" else "On-Device Insights",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.isUser) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (message.isUser) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            }
        }
    }
}
