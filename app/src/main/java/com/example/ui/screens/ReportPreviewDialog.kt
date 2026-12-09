package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.CurrencyCatalog
import com.example.data.model.Expense
import com.example.data.model.ExpenseSource
import com.example.data.model.ExpenseSummary
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.ExportFormat
import com.example.data.repository.ExpenseDataSupport
import com.example.data.repository.PdfReportExporter
import com.example.ui.components.accentColor
import com.example.ui.components.formatCurrencyWithCode
import com.example.ui.components.formatReadableDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class PreviewViewMode {
    DOCUMENT,
    STRUCTURED
}

private sealed interface RenderedPdfState {
    data object Loading : RenderedPdfState
    data class Ready(val pages: List<Bitmap>) : RenderedPdfState
    data object Unavailable : RenderedPdfState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportPreviewDialog(
    format: ExportFormat,
    expenses: List<Expense>,
    summary: ExpenseSummary,
    filters: ExportFilterSnapshot,
    onDismiss: () -> Unit,
    onSaveLocal: () -> Unit,
    onShareExport: () -> Unit
) {
    val context = LocalContext.current
    var viewMode by remember(format) {
        mutableStateOf(
            if (format == ExportFormat.PDF) PreviewViewMode.STRUCTURED else PreviewViewMode.STRUCTURED
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        BackHandler(onBack = onDismiss)

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("report_preview_dialog"),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Vista previa (${format.label})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${expenses.size} ${if (expenses.size == 1) "comprobante" else "comprobantes"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_report_preview_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cerrar vista previa")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onSaveLocal,
                            modifier = Modifier.testTag("preview_top_save_button")
                        ) {
                            Icon(Icons.Rounded.SaveAlt, contentDescription = "Guardar localmente")
                        }
                        IconButton(
                            onClick = onShareExport,
                            modifier = Modifier.testTag("preview_top_share_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Compartir reporte")
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp
                ) {
                    val fontScale = LocalDensity.current.fontScale
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        val useSideBySide = maxWidth >= 300.dp && fontScale <= 1.2f
                        if (useSideBySide) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onSaveLocal,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("preview_save_local_button")
                                ) {
                                    Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Guardar local",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = onShareExport,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("preview_share_button")
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Compartir",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onSaveLocal,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("preview_save_local_button")
                                ) {
                                    Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Guardar local")
                                }
                                Button(
                                    onClick = onShareExport,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("preview_share_button")
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Compartir")
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    SegmentedButton(
                        selected = viewMode == PreviewViewMode.STRUCTURED,
                        onClick = { viewMode = PreviewViewMode.STRUCTURED },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = {
                            Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("preview_mode_structured")
                    ) {
                        Text(
                            text = "Resumen y detalle",
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    SegmentedButton(
                        selected = viewMode == PreviewViewMode.DOCUMENT,
                        onClick = { viewMode = PreviewViewMode.DOCUMENT },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = {
                            Icon(
                                imageVector = if (format == ExportFormat.PDF) Icons.Rounded.PictureAsPdf else Icons.Rounded.Description,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("preview_mode_document")
                    ) {
                        Text(
                            text = if (format == ExportFormat.PDF) "Páginas PDF" else "Vista CSV",
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                when (viewMode) {
                    PreviewViewMode.STRUCTURED -> {
                        StructuredReportPreviewList(
                            expenses = expenses,
                            summary = summary,
                            filters = filters
                        )
                    }

                    PreviewViewMode.DOCUMENT -> {
                        if (format == ExportFormat.PDF) {
                            PdfDocumentPagesPreview(
                                context = context,
                                expenses = expenses,
                                summary = summary,
                                filters = filters
                            )
                        } else {
                            CsvTextPreview(expenses = expenses)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StructuredReportPreviewList(
    expenses: List<Expense>,
    summary: ExpenseSummary,
    filters: ExportFilterSnapshot
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("preview_structured_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = filters.reportTitle.ifBlank { "Reporte Contable" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("preview_report_title")
                    )
                    Text(
                        text = "Periodo: ${filters.periodLabel} • ${summary.receiptCount} ${if (summary.receiptCount == 1) "comprobante" else "comprobantes"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    val activeFilterDetails = buildList {
                        filters.categoryLabel?.let { add("Categoría: $it") }
                        filters.deductibleLabel?.let { if (it != "Todos") add("Deducibilidad: $it") }
                        filters.currencyLabel?.let { add("Moneda: $it") }
                        filters.sourceLabel?.let { add("Origen: $it") }
                        filters.sortLabel?.let { add("Orden: $it") }
                        filters.searchQuery.trim().takeIf { it.isNotBlank() }?.let { add("Búsqueda: \"$it\"") }
                    }
                    if (activeFilterDetails.isNotEmpty()) {
                        Text(
                            text = activeFilterDetails.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Totales agrupados por moneda",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    summary.currencySummaries.forEachIndexed { idx, cs ->
                        if (idx > 0) HorizontalDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${cs.currency} — ${CurrencyCatalog.displayName(cs.currency)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Total: ${formatCurrencyWithCode(cs.totalSpent, cs.currency)} • IVA: ${formatCurrencyWithCode(cs.totalTax, cs.currency)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Deducible: ${formatCurrencyWithCode(cs.deductibleTotal, cs.currency)} (${(cs.deductibleRatio * 100).toInt()}%) • No deducible: ${formatCurrencyWithCode(cs.nonDeductibleTotal, cs.currency)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Detalle de comprobantes (${expenses.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        itemsIndexed(expenses, key = { idx, item -> "${item.id}_$idx" }) { _, expense ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = expense.merchantName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${expense.parsedCategory.labelEs} • ${formatReadableDate(expense.receiptDate)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = expense.parsedCategory.accentColor()
                        )
                        val meta = buildList {
                            add(if (expense.deductible) "Deducible" else "No deducible")
                            add(if (expense.parsedSource == ExpenseSource.AI_SCAN) "IA" else "Manual")
                            expense.projectTag?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }.joinToString(" • ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = formatCurrencyWithCode(expense.totalAmount, expense.currency),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (expense.taxAmount > 0.0) {
                            Text(
                                text = "IVA ${formatCurrencyWithCode(expense.taxAmount, expense.currency)}",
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

@Composable
private fun PdfDocumentPagesPreview(
    context: Context,
    expenses: List<Expense>,
    summary: ExpenseSummary,
    filters: ExportFilterSnapshot
) {
    val pdfState by produceState<RenderedPdfState>(
        initialValue = RenderedPdfState.Loading,
        key1 = expenses,
        key2 = filters
    ) {
        value = withContext(Dispatchers.IO) {
            val fileResult = PdfReportExporter.generatePreviewPdfFile(
                context = context,
                expenses = expenses,
                summary = summary,
                filters = filters
            )
            val file = fileResult.getOrNull() ?: return@withContext RenderedPdfState.Unavailable
            runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val pages = (0 until renderer.pageCount).map { pageIndex ->
                            renderer.openPage(pageIndex).use { page ->
                                val targetWidth = 1080
                                val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                                val targetHeight = (page.height * scale).toInt().coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                                Canvas(bitmap).drawColor(AndroidColor.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bitmap
                            }
                        }
                        RenderedPdfState.Ready(pages)
                    }
                }
            }.getOrDefault(RenderedPdfState.Unavailable)
        }
    }

    when (val state = pdfState) {
        RenderedPdfState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator()
                    Text("Generando vista previa PDF...", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        is RenderedPdfState.Ready -> {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("preview_pdf_pages_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(state.pages) { index, bitmap ->
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Página ${index + 1} de ${state.pages.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Página ${index + 1} del reporte PDF",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        RenderedPdfState.Unavailable -> {
            StructuredReportPreviewList(
                expenses = expenses,
                summary = summary,
                filters = filters
            )
        }
    }
}

@Composable
private fun CsvTextPreview(expenses: List<Expense>) {
    val lines = remember(expenses) {
        ExpenseDataSupport.buildCsvContent(expenses)
            .removePrefix("\uFEFF")
            .lines()
            .filter { it.isNotBlank() }
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("preview_csv_lines_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(lines) { index, line ->
            Surface(
                color = if (index == 0) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.surface
                },
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp)
                )
            }
        }
    }
}
