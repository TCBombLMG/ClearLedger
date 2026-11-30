package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.BudgetCategory
import com.example.data.model.BudgetTransaction
import com.example.data.model.CategoryColor
import com.example.data.model.PaymentDirection
import com.example.data.model.TransactionSourceType
import com.example.data.model.UiState
import com.example.data.parser.FormatUtils
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun ActivityScreen(
    transactionsState: UiState<List<BudgetTransaction>>,
    categories: List<BudgetCategory>,
    selectedCategoryFilter: String?,
    onSelectCategoryFilter: (String?) -> Unit,
    onEditTransaction: (BudgetTransaction) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedDirectionFilter by remember { mutableStateOf<PaymentDirection?>(null) }
    var selectedSourceFilter by remember { mutableStateOf<TransactionSourceType?>(null) }
    val categoriesMap = remember(categories) { categories.associateBy { it.id } }

    when (transactionsState) {
        UiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = transactionsState.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        is UiState.Success -> {
            val filtered = remember(
                transactionsState.data,
                searchQuery,
                selectedCategoryFilter,
                selectedDirectionFilter,
                selectedSourceFilter
            ) {
                transactionsState.data.filter { txn ->
                    val matchesCategory = selectedCategoryFilter == null || txn.categoryId == selectedCategoryFilter
                    val matchesDirection = selectedDirectionFilter == null || txn.resolvedDirection == selectedDirectionFilter
                    val matchesSource = selectedSourceFilter == null || txn.resolvedSourceType == selectedSourceFilter
                    val q = searchQuery.trim()
                    val matchesSearch = q.isEmpty() ||
                        txn.merchant.contains(q, ignoreCase = true) ||
                        txn.note.orEmpty().contains(q, ignoreCase = true) ||
                        txn.bankAccountLabel.contains(q, ignoreCase = true)
                    matchesCategory && matchesDirection && matchesSource && matchesSearch
                }
            }

            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.activity_search_hint)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("activity_search_input")
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedCategoryFilter == null,
                            onClick = { onSelectCategoryFilter(null) },
                            label = { Text("All Categories") }
                        )
                        categories.forEach { cat ->
                            FilterChip(
                                selected = selectedCategoryFilter == cat.id,
                                onClick = {
                                    onSelectCategoryFilter(if (selectedCategoryFilter == cat.id) null else cat.id)
                                },
                                label = { Text(cat.name) }
                            )
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedDirectionFilter == null && selectedSourceFilter == null,
                            onClick = {
                                selectedDirectionFilter = null
                                selectedSourceFilter = null
                            },
                            label = { Text("All") }
                        )
                        PaymentDirection.entries.forEach { dir ->
                            FilterChip(
                                selected = selectedDirectionFilter == dir,
                                onClick = {
                                    selectedDirectionFilter = if (selectedDirectionFilter == dir) null else dir
                                },
                                label = { Text(dir.label) }
                            )
                        }
                        TransactionSourceType.entries.forEach { src ->
                            FilterChip(
                                selected = selectedSourceFilter == src,
                                onClick = {
                                    selectedSourceFilter = if (selectedSourceFilter == src) null else src
                                },
                                label = { Text(src.label) }
                            )
                        }
                    }
                }

                item {
                    val totalOut = filtered.filter { it.resolvedDirection == PaymentDirection.OUTGOING }.sumOf { it.amountCents }
                    val totalIn = filtered.filter { it.resolvedDirection == PaymentDirection.INCOMING }.sumOf { it.amountCents }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${filtered.size} payments",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (totalIn > 0L) {
                                Text(
                                    text = "+${FormatUtils.formatCents(totalIn)}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = CategoryColor.EMERALD.accent
                                )
                            }
                            if (totalOut > 0L || totalIn == 0L) {
                                Text(
                                    text = "-${FormatUtils.formatCents(totalOut)}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily)
                                )
                            }
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(20.dp)) {
                                Text(
                                    text = "No matching payments",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Adjust your filters or add payments from Bank Sync or the + button.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { txn ->
                        TransactionRowCard(
                            transaction = txn,
                            category = categoriesMap[txn.categoryId],
                            onClick = { onEditTransaction(txn) }
                        )
                    }
                }
            }
        }
    }
}
