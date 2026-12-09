package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CurrencyCatalog
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseSource
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.ExportFormat
import com.example.ui.components.EmptyExpensesState
import com.example.ui.components.ExpenseFiltersBottomSheet
import com.example.ui.components.accentColor
import com.example.ui.components.formatCurrencyWithCode
import com.example.ui.components.formatMonthLabel
import com.example.ui.viewmodel.DashboardViewData
import com.example.ui.viewmodel.DeductibleFilter
import com.example.ui.viewmodel.ExpenseSortOrder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    data: DashboardViewData,
    preferredExportFormat: ExportFormat = ExportFormat.CSV,
    onExport: (ExportFormat) -> Unit,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier,
    onExportWithTitle: ((ExportFormat, String) -> Unit)? = null,
    onSaveLocal: (ExportFormat, String) -> Unit = { _, _ -> },
    onSelectMonth: (String) -> Unit = {},
    onToggleCategory: (ExpenseCategory) -> Unit = {},
    onClearCategories: () -> Unit = {},
    onSelectDeductibleFilter: (DeductibleFilter) -> Unit = {},
    onSelectCurrency: (String?) -> Unit = {},
    onSelectSource: (ExpenseSource?) -> Unit = {},
    onSelectSortOrder: (ExpenseSortOrder) -> Unit = {},
    onClearFilters: () -> Unit = {}
) {
    val summary = data.summary
    var selectedFormat by remember(preferredExportFormat) {
        mutableStateOf(preferredExportFormat)
    }
    var reportTitle by rememberSaveable { mutableStateOf("Reporte Contable") }
    var showPreviewDialog by remember { mutableStateOf(false) }
    var showFiltersSheet by remember { mutableStateOf(false) }

    val triggerShareExport: (ExportFormat) -> Unit = { fmt ->
        if (onExportWithTitle != null) {
            onExportWithTitle(fmt, reportTitle)
        } else {
            onExport(fmt)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("reports_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${reportTitle.trim().ifBlank { "Reporte contable" }} (${formatMonthLabel(data.filters.selectedMonthKey)})",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f)
                        )
                        if (data.filters.activeFilterCount > 0) {
                            TextButton(
                                onClick = onClearFilters,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Limpiar")
                            }
                        }
                    }

                    Text(
                        text = "Revisa tu reporte dentro de la app, guárdalo localmente en el dispositivo o compártelo en CSV o PDF.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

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
                                Text(if (activeCount > 0) "Filtros ($activeCount)" else "Filtrar reporte")
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("reports_open_filters_button")
                        )
                        if (data.filters.selectedCategories.isNotEmpty()) {
                            FilterChip(
                                selected = true,
                                onClick = { showFiltersSheet = true },
                                label = {
                                    Text(data.filters.selectedCategories.joinToString(", ") { it.labelEs })
                                }
                            )
                        }
                        if (data.filters.selectedCurrency != null) {
                            FilterChip(
                                selected = true,
                                onClick = { onSelectCurrency(null) },
                                label = { Text("Moneda: ${data.filters.selectedCurrency}") }
                            )
                        }
                        if (data.filters.deductibleFilter != DeductibleFilter.ALL) {
                            FilterChip(
                                selected = true,
                                onClick = { onSelectDeductibleFilter(DeductibleFilter.ALL) },
                                label = { Text(data.filters.deductibleFilter.labelEs) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = reportTitle,
                        onValueChange = { reportTitle = it.take(80) },
                        label = { Text("Título del reporte") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("report_title_input")
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Formato de reporte (preferido: ${preferredExportFormat.label})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ExportFormat.entries.forEachIndexed { index, format ->
                                SegmentedButton(
                                    selected = selectedFormat == format,
                                    onClick = { selectedFormat = format },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = ExportFormat.entries.size
                                    ),
                                    icon = {
                                        Icon(
                                            imageVector = if (format == ExportFormat.PDF) {
                                                Icons.Rounded.PictureAsPdf
                                            } else {
                                                Icons.Rounded.Description
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("report_format_${format.name}")
                                ) {
                                    Text(
                                        text = format.label,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    val hasExpenses = data.filteredExpenses.isNotEmpty()
                    val fontScale = LocalDensity.current.fontScale
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val useSideBySide = maxWidth >= 240.dp && fontScale <= 1.25f
                        if (useSideBySide) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PreviewReportButton(
                                    expenseCount = data.filteredExpenses.size,
                                    enabled = hasExpenses,
                                    onClick = { showPreviewDialog = true },
                                    modifier = Modifier.weight(1f)
                                )
                                SaveLocalReportButton(
                                    enabled = hasExpenses,
                                    onClick = { onSaveLocal(selectedFormat, reportTitle) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PreviewReportButton(
                                    expenseCount = data.filteredExpenses.size,
                                    enabled = hasExpenses,
                                    onClick = { showPreviewDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                SaveLocalReportButton(
                                    enabled = hasExpenses,
                                    onClick = { onSaveLocal(selectedFormat, reportTitle) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    ShareExportReportButton(
                        format = selectedFormat,
                        enabled = hasExpenses,
                        onClick = { triggerShareExport(selectedFormat) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (data.filteredExpenses.isEmpty()) {
            item {
                EmptyExpensesState(
                    title = "Sin datos para reportar",
                    subtitle = "Escanea o agrega al menos un comprobante para ver el resumen fiscal y exportar CSV o PDF.",
                    actionLabel = "Registrar gasto",
                    onActionClick = onScanClick
                )
            }
        } else {
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Balance fiscal",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (summary.hasMixedCurrencies) {
                            Text(
                                text = "Totales separados por moneda (sin conversión)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        summary.currencySummaries.forEachIndexed { index, cs ->
                            if (index > 0) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            }
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("report_balance_${cs.currency}")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${cs.currency} — ${CurrencyCatalog.displayName(cs.currency)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${cs.receiptCount} ${if (cs.receiptCount == 1) "recibo" else "recibos"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                ReportMetricRow(
                                    label = "Total acumulado",
                                    value = formatCurrencyWithCode(cs.totalSpent, cs.currency)
                                )
                                ReportMetricRow(
                                    label = "IVA / Impuestos incluidos",
                                    value = formatCurrencyWithCode(cs.totalTax, cs.currency)
                                )
                                ReportMetricRow(
                                    label = "Gasto deducible",
                                    value = formatCurrencyWithCode(cs.deductibleTotal, cs.currency)
                                )
                                ReportMetricRow(
                                    label = "No deducible",
                                    value = formatCurrencyWithCode(cs.nonDeductibleTotal, cs.currency)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Proporción deducible (${cs.currency})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${(cs.deductibleRatio * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { cs.deductibleRatio },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(MaterialTheme.shapes.small)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Resumen por categoría",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        summary.currencySummaries.forEachIndexed { index, cs ->
                            if (index > 0) {
                                HorizontalDivider()
                            }
                            if (summary.hasMixedCurrencies) {
                                Text(
                                    text = "${cs.currency} • ${formatCurrencyWithCode(cs.totalSpent, cs.currency)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("report_categories_${cs.currency}")
                                )
                            }
                            cs.categories.forEach { cat ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = cat.category.labelEs,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = cat.category.accentColor()
                                            )
                                            Text(
                                                text = "${cat.count} ${if (cat.count == 1) "comprobante" else "comprobantes"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = formatCurrencyWithCode(cat.totalAmount, cs.currency),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${(cat.fraction * 100).toInt()}%",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPreviewDialog) {
        val snapshot = ExportFilterSnapshot(
            periodLabel = formatMonthLabel(data.filters.selectedMonthKey),
            categoryLabel = data.filters.selectedCategories.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.labelEs },
            searchQuery = data.filters.searchQuery,
            onlyDeductible = data.filters.onlyDeductible,
            reportTitle = reportTitle.trim().ifBlank { "Reporte Contable" },
            deductibleLabel = data.filters.deductibleFilter.labelEs,
            currencyLabel = data.filters.selectedCurrency,
            sourceLabel = when (data.filters.selectedSource) {
                ExpenseSource.AI_SCAN -> "Escaneo IA"
                ExpenseSource.MANUAL -> "Manual"
                null -> null
            },
            sortLabel = data.filters.sortOrder.takeIf { it != ExpenseSortOrder.DATE_DESC }?.labelEs
        )
        ReportPreviewDialog(
            format = selectedFormat,
            expenses = data.filteredExpenses,
            summary = data.summary,
            filters = snapshot,
            onDismiss = { showPreviewDialog = false },
            onSaveLocal = { onSaveLocal(selectedFormat, reportTitle) },
            onShareExport = { triggerShareExport(selectedFormat) }
        )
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
}

@Composable
private fun PreviewReportButton(
    expenseCount: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("preview_report_button")
    ) {
        Icon(
            imageVector = Icons.Rounded.Visibility,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "${stringResource(R.string.action_preview_report)} ($expenseCount)",
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SaveLocalReportButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("save_local_report_button")
    ) {
        Icon(
            imageVector = Icons.Rounded.SaveAlt,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = stringResource(R.string.action_save_local),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ShareExportReportButton(
    format: ExportFormat,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("export_report_button")
    ) {
        Icon(
            imageVector = Icons.Rounded.Share,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        val actionLabel = if (format == ExportFormat.PDF) {
            stringResource(R.string.action_export_pdf)
        } else {
            stringResource(R.string.action_export_csv)
        }
        Text(
            text = actionLabel,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ReportMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}
