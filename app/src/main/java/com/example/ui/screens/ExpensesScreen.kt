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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseSource
import com.example.ui.components.EmptyExpensesState
import com.example.ui.components.ExpenseDetailContent
import com.example.ui.components.ExpenseFiltersBottomSheet
import com.example.ui.components.ExpenseListItemCard
import com.example.ui.components.formatMonthLabel
import com.example.ui.components.icon
import com.example.ui.viewmodel.DashboardViewData
import com.example.ui.viewmodel.DeductibleFilter
import com.example.ui.viewmodel.ExpenseFilters
import com.example.ui.viewmodel.ExpenseSortOrder
import com.example.ui.viewmodel.ExpensesUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    data: DashboardViewData,
    selectedExpense: Expense?,
    isWideLayout: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectMonth: (String) -> Unit = {},
    onToggleCategory: (ExpenseCategory) -> Unit,
    onClearCategories: () -> Unit = {},
    onToggleDeductible: () -> Unit,
    onSelectDeductibleFilter: (DeductibleFilter) -> Unit = {},
    onSelectCurrency: (String?) -> Unit = {},
    onSelectSource: (ExpenseSource?) -> Unit = {},
    onSelectSortOrder: (ExpenseSortOrder) -> Unit = {},
    onClearFilters: () -> Unit,
    onExpenseClick: (Expense) -> Unit,
    onEditExpense: (Expense) -> Unit,
    onDeleteExpense: (String) -> Unit,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFiltersSheet by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    val listContent: @Composable (Modifier) -> Unit = { listModifier ->
        Column(modifier = listModifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = data.filters.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = {
                        Text(
                            text = "Buscar por comercio o fecha",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (data.filters.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchChange("") },
                                    modifier = Modifier.testTag("expenses_search_clear_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Clear,
                                        contentDescription = "Limpiar búsqueda"
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showDatePicker = true },
                                modifier = Modifier.testTag("expenses_search_date_picker_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarToday,
                                    contentDescription = "Filtrar por fecha",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expenses_search_input")
                )

                // Row 1: Extended filter controls (sheet trigger, period, deductibility, currency, source, sort)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val activeCount = data.filters.activeFilterCount
                    FilterChip(
                        selected = activeCount > 0,
                        onClick = { showFiltersSheet = true },
                        label = {
                            Text(if (activeCount > 0) "Filtros ($activeCount)" else "Más filtros")
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.FilterList,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("open_filters_sheet_button")
                    )

                    if (data.filters.selectedMonthKey != ExpenseFilters.ALL_MONTHS_KEY) {
                        FilterChip(
                            selected = true,
                            onClick = { showFiltersSheet = true },
                            label = { Text(formatMonthLabel(data.filters.selectedMonthKey)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("filter_month_active_chip")
                        )
                    }

                    FilterChip(
                        selected = data.filters.deductibleFilter != DeductibleFilter.ALL,
                        onClick = {
                            val next = when (data.filters.deductibleFilter) {
                                DeductibleFilter.ALL -> DeductibleFilter.DEDUCTIBLE_ONLY
                                DeductibleFilter.DEDUCTIBLE_ONLY -> DeductibleFilter.NON_DEDUCTIBLE_ONLY
                                DeductibleFilter.NON_DEDUCTIBLE_ONLY -> DeductibleFilter.ALL
                            }
                            if (next == DeductibleFilter.DEDUCTIBLE_ONLY && data.filters.deductibleFilter == DeductibleFilter.ALL) {
                                onToggleDeductible()
                            } else {
                                onSelectDeductibleFilter(next)
                            }
                        },
                        label = {
                            val label = when (data.filters.deductibleFilter) {
                                DeductibleFilter.ALL -> "Solo deducibles"
                                DeductibleFilter.DEDUCTIBLE_ONLY -> "Solo deducibles"
                                DeductibleFilter.NON_DEDUCTIBLE_ONLY -> "No deducibles"
                            }
                            Text(label)
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("filter_deductible_chip")
                    )

                    if (data.availableCurrencies.size > 1) {
                        data.availableCurrencies.forEach { code ->
                            FilterChip(
                                selected = data.filters.selectedCurrency == code,
                                onClick = { onSelectCurrency(code) },
                                label = { Text(code) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                modifier = Modifier.testTag("filter_currency_$code")
                            )
                        }
                    }

                    FilterChip(
                        selected = data.filters.selectedSource == ExpenseSource.AI_SCAN,
                        onClick = { onSelectSource(ExpenseSource.AI_SCAN) },
                        label = { Text("Escaneo IA") },
                        leadingIcon = {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("filter_source_AI_SCAN")
                    )

                    FilterChip(
                        selected = data.filters.selectedSource == ExpenseSource.MANUAL,
                        onClick = { onSelectSource(ExpenseSource.MANUAL) },
                        label = { Text("Manual") },
                        leadingIcon = {
                            Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("filter_source_MANUAL")
                    )

                    FilterChip(
                        selected = data.filters.sortOrder != ExpenseSortOrder.DATE_DESC,
                        onClick = {
                            val entries = ExpenseSortOrder.entries
                            val nextIdx = (entries.indexOf(data.filters.sortOrder) + 1) % entries.size
                            onSelectSortOrder(entries[nextIdx])
                        },
                        label = { Text(data.filters.sortOrder.labelEs) },
                        leadingIcon = {
                            Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("filter_sort_chip")
                    )
                }

                // Row 2: Multi-select category chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExpenseCategory.entries.forEach { category ->
                        FilterChip(
                            selected = category in data.filters.selectedCategories,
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
                        val hasFilters = data.filters.activeFilterCount > 0
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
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

    if (showFiltersSheet) {
        ExpenseFiltersBottomSheet(
            filters = data.filters,
            availableMonths = data.availableMonths,
            availableCurrencies = data.availableCurrencies,
            onSelectMonth = onSelectMonth,
            onToggleCategory = onToggleCategory,
            onClearCategories = onClearCategories,
            onSelectDeductible = onSelectDeductibleFilter,
            onSelectCurrency = onSelectCurrency,
            onSelectSource = onSelectSource,
            onSelectSortOrder = onSelectSortOrder,
            onClearAll = onClearFilters,
            onDismiss = { showFiltersSheet = false }
        )
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedMillis = datePickerState.selectedDateMillis
                        if (selectedMillis != null) {
                            val isoFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("UTC")
                            }
                            onSearchChange(isoFormatter.format(Date(selectedMillis)))
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.testTag("expenses_date_picker_confirm")
                ) {
                    Text("Aplicar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancelar")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
