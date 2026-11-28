package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.ui.components.EmptyExpensesState
import com.example.ui.components.ExpenseDetailContent
import com.example.ui.components.ExpenseListItemCard
import com.example.ui.components.icon
import com.example.ui.viewmodel.DashboardViewData
import com.example.ui.viewmodel.ExpensesUiState

@Composable
fun ExpensesScreen(
    data: DashboardViewData,
    selectedExpense: Expense?,
    isWideLayout: Boolean,
    onSearchChange: (String) -> Unit,
    onToggleCategory: (ExpenseCategory) -> Unit,
    onToggleDeductible: () -> Unit,
    onClearFilters: () -> Unit,
    onExpenseClick: (Expense) -> Unit,
    onEditExpense: (Expense) -> Unit,
    onDeleteExpense: (String) -> Unit,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listContent: @Composable (Modifier) -> Unit = { listModifier ->
        Column(modifier = listModifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = data.filters.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Buscar comercio, proyecto o categoría") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (data.filters.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Limpiar búsqueda")
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expenses_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = data.filters.onlyDeductible,
                        onClick = onToggleDeductible,
                        label = { Text("Solo deducibles") },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("filter_deductible_chip")
                    )

                    ExpenseCategory.entries.forEach { category ->
                        FilterChip(
                            selected = data.filters.selectedCategory == category,
                            onClick = { onToggleCategory(category) },
                            label = { Text(category.labelEs) },
                            leadingIcon = {
                                Icon(
                                    imageVector = category.icon(),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("filter_category_${category.name}")
                        )
                    }
                }
            }

            when (val state = data.uiState) {
                ExpensesUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                is ExpensesUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = state.message,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                is ExpensesUiState.Success -> {
                    if (data.filteredExpenses.isEmpty()) {
                        val hasFilters = data.filters.selectedCategory != null ||
                            data.filters.onlyDeductible ||
                            data.filters.searchQuery.isNotBlank() ||
                            data.filters.selectedMonthKey != "ALL"
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            EmptyExpensesState(
                                title = if (hasFilters) "Sin resultados con estos filtros" else "No hay gastos todavía",
                                subtitle = if (hasFilters) {
                                    "Prueba limpiar los filtros activos o registra un nuevo recibo."
                                } else {
                                    "Escanea un comprobante o agrega un gasto manual."
                                },
                                actionLabel = if (hasFilters) "Limpiar filtros" else "Escanear recibo",
                                onActionClick = if (hasFilters) onClearFilters else onScanClick
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                items = data.filteredExpenses,
                                key = { it.id }
                            ) { expense ->
                                ExpenseListItemCard(
                                    expense = expense,
                                    isSelected = isWideLayout && selectedExpense?.id == expense.id,
                                    onClick = { onExpenseClick(expense) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isWideLayout) {
        Row(modifier = modifier.fillMaxSize()) {
            listContent(Modifier.weight(1.1f))
            VerticalDivider(modifier = Modifier.fillMaxHeight())
            Box(
                modifier = Modifier
                    .weight(0.9f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                if (selectedExpense != null) {
                    ExpenseDetailContent(
                        expense = selectedExpense,
                        onEdit = { onEditExpense(selectedExpense) },
                        onDelete = { onDeleteExpense(selectedExpense.id) }
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.large
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ReceiptLong,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(18.dp)
                                    .size(36.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Selecciona un gasto",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Toca cualquier recibo de la lista para ver sus conceptos, IVA y opciones de edición.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    } else {
        listContent(modifier)
    }
}
