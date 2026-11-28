package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CurrencyCatalog
import com.example.data.model.ExportFormat
import com.example.ui.components.EmptyExpensesState
import com.example.ui.components.accentColor
import com.example.ui.components.formatCurrencyWithCode
import com.example.ui.components.formatMonthLabel
import com.example.ui.viewmodel.DashboardViewData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    data: DashboardViewData,
    preferredExportFormat: ExportFormat = ExportFormat.CSV,
    onExport: (ExportFormat) -> Unit,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val summary = data.summary
    var selectedFormat by remember(preferredExportFormat) {
        mutableStateOf(preferredExportFormat)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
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
                    Text(
                        text = "Reporte contable (${formatMonthLabel(data.filters.selectedMonthKey)})",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Exporta tus gastos filtrados en CSV o PDF local paginado con totales agrupados por moneda.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Formato para esta exportación (preferido: ${preferredExportFormat.label})",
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
                                    modifier = Modifier.testTag("report_format_${format.name}")
                                ) {
                                    Text(format.label)
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { onExport(selectedFormat) },
                        enabled = data.filteredExpenses.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("export_report_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileDownload,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        val actionLabel = if (selectedFormat == ExportFormat.PDF) {
                            stringResource(R.string.action_export_pdf)
                        } else {
                            stringResource(R.string.action_export_csv)
                        }
                        Text(text = "$actionLabel (${data.filteredExpenses.size})")
                    }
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
