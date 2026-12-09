package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CurrencyCatalog
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.RecurringBillReminder
import com.example.ui.components.CategoryBreakdownCard
import com.example.ui.components.CategoryDonutChartCard
import com.example.ui.components.EmptyExpensesState
import com.example.ui.components.ExpenseListItemCard
import com.example.ui.components.HeroSummaryCard
import com.example.ui.components.MonthlySpendingLimitCard
import com.example.ui.components.MonthlyTrendsAndComparisonCard
import com.example.ui.components.RecurringRemindersCard
import com.example.ui.components.formatMonthLabel
import com.example.ui.viewmodel.DashboardViewData
import com.example.ui.viewmodel.ExpenseFilters
import com.example.ui.viewmodel.ExpensesUiState

@Composable
fun DashboardScreen(
    data: DashboardViewData,
    fallbackCurrency: String = CurrencyCatalog.DEFAULT_CURRENCY_CODE,
    onSelectMonth: (String) -> Unit,
    onToggleCategory: (ExpenseCategory) -> Unit,
    onClearFilters: () -> Unit = {},
    onExpenseClick: (Expense) -> Unit,
    onScanClick: () -> Unit,
    onViewAllExpenses: () -> Unit,
    modifier: Modifier = Modifier,
    onUpdateSpendingLimit: (Double) -> Unit = {},
    onQuickRegisterRecurring: (RecurringBillReminder) -> Unit = {},
    onEditRecurring: (RecurringBillReminder) -> Unit = {}
) {
    when (val state = data.uiState) {
        ExpensesUiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        is ExpensesUiState.Error -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(
                        text = state.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        is ExpensesUiState.Success -> {
            LazyColumn(
                modifier = modifier
                    .fillMaxSize()
                    .testTag("dashboard_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (data.availableMonths.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = data.filters.selectedMonthKey == ExpenseFilters.ALL_MONTHS_KEY,
                                onClick = { onSelectMonth(ExpenseFilters.ALL_MONTHS_KEY) },
                                label = { Text("Todos") },
                                modifier = Modifier.testTag("month_chip_all")
                            )
                            data.availableMonths.forEach { monthKey ->
                                FilterChip(
                                    selected = data.filters.selectedMonthKey == monthKey,
                                    onClick = { onSelectMonth(monthKey) },
                                    label = { Text(formatMonthLabel(monthKey)) },
                                    modifier = Modifier.testTag("month_chip_$monthKey")
                                )
                            }
                        }
                    }
                }

                if (data.filters.activeFilterCount > 0) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Filtros activos (${data.filters.activeFilterCount})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                TextButton(
                                    onClick = onClearFilters,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Limpiar")
                                }
                            }
                        }
                    }
                }

                item {
                    HeroSummaryCard(
                        summary = data.summary,
                        monthLabel = formatMonthLabel(data.filters.selectedMonthKey),
                        fallbackCurrency = fallbackCurrency
                    )
                }

                item {
                    MonthlySpendingLimitCard(
                        status = data.spendingLimitStatus,
                        onUpdateLimit = onUpdateSpendingLimit
                    )
                }

                if (data.recurringReminders.isNotEmpty()) {
                    item {
                        RecurringRemindersCard(
                            reminders = data.recurringReminders,
                            onQuickRegister = onQuickRegisterRecurring,
                            onEditAndRegister = onEditRecurring
                        )
                    }
                }

                if (data.availableMonths.isNotEmpty() || data.currentMonthSummary.receiptCount > 0) {
                    item {
                        CategoryDonutChartCard(
                            currentMonthKey = data.currentMonthKey,
                            currentMonthSummary = data.currentMonthSummary,
                            selectedCategory = data.filters.selectedCategory,
                            selectedCategories = data.filters.selectedCategories,
                            onCategoryClick = onToggleCategory
                        )
                    }
                }

                if (data.currencyTrends.isNotEmpty()) {
                    item {
                        MonthlyTrendsAndComparisonCard(
                            currencyTrends = data.currencyTrends
                        )
                    }
                }

                if (data.summary.currencySummaries.any { it.categories.isNotEmpty() }) {
                    item {
                        CategoryBreakdownCard(
                            currencySummaries = data.summary.currencySummaries,
                            selectedCategory = data.filters.selectedCategory,
                            selectedCategories = data.filters.selectedCategories,
                            onCategoryClick = onToggleCategory
                        )
                    }
                }

                if (data.filteredExpenses.isEmpty()) {
                    item {
                        EmptyExpensesState(
                            title = stringResource(R.string.empty_expenses_title),
                            subtitle = stringResource(R.string.empty_expenses_subtitle),
                            actionLabel = "Escanear primer recibo",
                            onActionClick = onScanClick
                        )
                    }
                } else {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Movimientos recientes",
                                style = MaterialTheme.typography.titleLarge
                            )
                            if (data.filteredExpenses.size > 5) {
                                TextButton(
                                    onClick = onViewAllExpenses,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Ver todos")
                                }
                            }
                        }
                    }

                    items(
                        items = data.filteredExpenses.take(6),
                        key = { it.id }
                    ) { expense ->
                        ExpenseListItemCard(
                            expense = expense,
                            onClick = { onExpenseClick(expense) }
                        )
                    }
                }
            }
        }
    }
}
