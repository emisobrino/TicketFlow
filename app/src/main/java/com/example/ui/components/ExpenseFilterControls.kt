package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseSource
import com.example.ui.viewmodel.DeductibleFilter
import com.example.ui.viewmodel.ExpenseFilters
import com.example.ui.viewmodel.ExpenseSortOrder

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpenseFiltersBottomSheet(
    filters: ExpenseFilters,
    availableMonths: List<String>,
    availableCurrencies: List<String>,
    onSelectMonth: (String) -> Unit,
    onToggleCategory: (ExpenseCategory) -> Unit,
    onClearCategories: () -> Unit,
    onSelectDeductible: (DeductibleFilter) -> Unit,
    onSelectCurrency: (String?) -> Unit,
    onSelectSource: (ExpenseSource?) -> Unit,
    onSelectSortOrder: (ExpenseSortOrder) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Filtros y orden",
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
                if (filters.activeFilterCount > 0) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("clear_filters_sheet_button")
                    ) {
                        Text("Limpiar todo")
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (availableMonths.isNotEmpty()) {
                    FilterSection(title = "Periodo") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = filters.selectedMonthKey == ExpenseFilters.ALL_MONTHS_KEY,
                                onClick = { onSelectMonth(ExpenseFilters.ALL_MONTHS_KEY) },
                                label = { Text("Todo el historial") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                modifier = Modifier.testTag("sheet_month_ALL")
                            )
                            availableMonths.forEach { monthKey ->
                                FilterChip(
                                    selected = filters.selectedMonthKey == monthKey,
                                    onClick = { onSelectMonth(monthKey) },
                                    label = { Text(formatMonthLabel(monthKey)) },
                                    modifier = Modifier.testTag("sheet_month_$monthKey")
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                }

                FilterSection(title = "Deducibilidad") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DeductibleFilter.entries.forEach { option ->
                            val selected = filters.deductibleFilter == option
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectDeductible(option) },
                                label = { Text(option.labelEs) },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                modifier = Modifier.testTag("sheet_deductible_${option.name}")
                            )
                        }
                    }
                }

                if (availableCurrencies.isNotEmpty()) {
                    HorizontalDivider()
                    FilterSection(title = "Moneda") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = filters.selectedCurrency == null,
                                onClick = { onSelectCurrency(null) },
                                label = { Text("Todas") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                modifier = Modifier.testTag("sheet_currency_ALL")
                            )
                            availableCurrencies.forEach { code ->
                                FilterChip(
                                    selected = filters.selectedCurrency == code,
                                    onClick = { onSelectCurrency(code) },
                                    label = { Text(code) },
                                    modifier = Modifier.testTag("sheet_currency_$code")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                FilterSection(title = "Origen del registro") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = filters.selectedSource == null,
                            onClick = { onSelectSource(null) },
                            label = { Text("Todos") },
                            modifier = Modifier.testTag("sheet_source_ALL")
                        )
                        FilterChip(
                            selected = filters.selectedSource == ExpenseSource.AI_SCAN,
                            onClick = { onSelectSource(ExpenseSource.AI_SCAN) },
                            label = { Text("Escaneo IA") },
                            leadingIcon = {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("sheet_source_AI_SCAN")
                        )
                        FilterChip(
                            selected = filters.selectedSource == ExpenseSource.MANUAL,
                            onClick = { onSelectSource(ExpenseSource.MANUAL) },
                            label = { Text("Carga manual") },
                            leadingIcon = {
                                Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("sheet_source_MANUAL")
                        )
                    }
                }

                HorizontalDivider()
                FilterSection(
                    title = "Categorías (puedes elegir varias)",
                    trailingAction = if (filters.selectedCategories.isNotEmpty()) {
                        {
                            TextButton(
                                onClick = onClearCategories,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Todas")
                            }
                        }
                    } else null
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ExpenseCategory.entries.forEach { category ->
                            val selected = category in filters.selectedCategories
                            FilterChip(
                                selected = selected,
                                onClick = { onToggleCategory(category) },
                                label = { Text(category.labelEs) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = category.icon(),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("sheet_category_${category.name}")
                            )
                        }
                    }
                    Text(
                        text = "Servicios incluye UTE, Antel, agua e internet.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()
                FilterSection(title = "Ordenar comprobantes") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ExpenseSortOrder.entries.forEach { order ->
                            val selected = filters.sortOrder == order
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectSortOrder(order) },
                                label = { Text(order.labelEs) },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                modifier = Modifier.testTag("sheet_sort_${order.name}")
                            )
                        }
                    }
                }
            }

            val fontScale = LocalDensity.current.fontScale
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                val useSideBySide = maxWidth >= 280.dp && fontScale <= 1.15f
                if (useSideBySide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onClearAll,
                            enabled = filters.activeFilterCount > 0,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Restablecer",
                                textAlign = TextAlign.Center
                            )
                        }
                        Button(
                            onClick = onDismiss,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("apply_filters_button")
                        ) {
                            Text(
                                text = "Aplicar",
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onDismiss,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("apply_filters_button")
                        ) {
                            Text(
                                text = "Aplicar",
                                textAlign = TextAlign.Center
                            )
                        }
                        OutlinedButton(
                            onClick = onClearAll,
                            enabled = filters.activeFilterCount > 0,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Restablecer",
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterSection(
    title: String,
    trailingAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            trailingAction?.invoke()
        }
        content()
    }
}
