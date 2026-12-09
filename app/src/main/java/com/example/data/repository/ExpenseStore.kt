package com.example.data.repository

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.CurrencyCatalog
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.example.data.model.ExpenseSummary
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.ExportFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Locale

interface ExpenseStore {
    fun observeExpenses(userId: String): Flow<List<Expense>>
    fun observeCurrentMonthTotals(userId: String, monthKey: String): Flow<Map<String, Double>> =
        observeExpenses(userId).map { expenses ->
            ExpenseDataSupport.sumTotalsByCurrency(expenses, monthKey)
        }
    fun observePendingSyncCount(userId: String): Flow<Int>
    suspend fun syncPending(userId: String): Result<Int>
    suspend fun addExpense(userId: String, draft: ExpenseDraftInput): Result<String>
    suspend fun updateExpense(userId: String, expenseId: String, draft: ExpenseDraftInput): Result<Unit>
    suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit>
    suspend fun exportExpensesToCsv(
        context: Context,
        expenses: List<Expense>,
        fileLabel: String
    ): Result<Uri>
    suspend fun exportExpensesToPdf(
        context: Context,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot,
        fileLabel: String
    ): Result<Uri>
    suspend fun saveReportToLocalUri(
        context: Context,
        targetUri: Uri,
        format: ExportFormat,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot
    ): Result<Unit> = ExpenseDataSupport.saveToLocalUri(
        context = context,
        targetUri = targetUri,
        format = format,
        expenses = expenses,
        summary = summary,
        filters = filters
    )
}

data class NormalizedExpenseInput(
    val merchantName: String,
    val totalAmount: Double,
    val taxAmount: Double,
    val subtotalAmount: Double,
    val currency: String,
    val category: ExpenseCategory,
    val receiptDate: String,
    val monthKey: String,
    val projectTag: String?,
    val deductible: Boolean,
    val notes: String?,
    val lineItemsSummary: List<String>,
    val source: ExpenseSource,
    val recurring: Boolean = false,
    val dueDayOfMonth: Int? = null,
    val attachmentUri: String? = null,
    val attachmentMimeType: String? = null
)

object ExpenseDataSupport {
    fun validateAndNormalize(draft: ExpenseDraftInput): NormalizedExpenseInput {
        val merchant = draft.merchantName.trim().take(120)
        require(merchant.isNotEmpty()) { "Ingresa el nombre del comercio o proveedor." }

        require(draft.totalAmount >= 0.0 && draft.totalAmount <= 10_000_000.0) {
            "El importe total debe estar entre 0 y 10,000,000."
        }
        require(draft.taxAmount >= 0.0 && draft.taxAmount <= 10_000_000.0) {
            "El impuesto debe ser mayor o igual a 0."
        }
        require(draft.subtotalAmount >= 0.0 && draft.subtotalAmount <= 10_000_000.0) {
            "El subtotal debe ser mayor o igual a 0."
        }

        val currency = draft.currency.trim().uppercase(Locale.US)
            .replace(Regex("[^A-Z]"), "")
            .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
            .take(6)
        require(currency.length in 3..6) { "La moneda debe tener entre 3 y 6 letras (ej. USD, MXN)." }

        val date = draft.receiptDate.trim()
        require(isValidIsoDate(date)) {
            "La fecha debe tener formato AAAA-MM-DD."
        }
        val monthKey = date.substring(0, 7)

        val projectTag = draft.projectTag.trim().take(60).ifBlank { null }
        val notes = draft.notes.trim().take(500).ifBlank { null }
        val items = draft.lineItemsSummary
            .map { it.trim().take(120) }
            .filter { it.isNotEmpty() }
            .take(25)

        val dayFromDate = date.substring(8, 10).toIntOrNull()?.coerceIn(1, 31) ?: 1
        val dueDay = if (draft.recurring) {
            val candidate = draft.dueDayOfMonth ?: dayFromDate
            require(candidate in 1..31) { "El día de vencimiento debe estar entre 1 y 31." }
            candidate
        } else {
            null
        }
        val attachmentUri = draft.attachmentUri?.trim()?.take(500)?.ifBlank { null }
        val attachmentMime = if (attachmentUri != null) {
            draft.attachmentMimeType?.trim()?.take(100)?.ifBlank { null }
        } else {
            null
        }

        return NormalizedExpenseInput(
            merchantName = merchant,
            totalAmount = roundTwoDecimals(draft.totalAmount),
            taxAmount = roundTwoDecimals(draft.taxAmount),
            subtotalAmount = roundTwoDecimals(draft.subtotalAmount),
            currency = currency,
            category = draft.category,
            receiptDate = date,
            monthKey = monthKey,
            projectTag = projectTag,
            deductible = draft.deductible,
            notes = notes,
            lineItemsSummary = items,
            source = draft.source,
            recurring = draft.recurring,
            dueDayOfMonth = dueDay,
            attachmentUri = attachmentUri,
            attachmentMimeType = attachmentMime
        )
    }

    fun buildCsvContent(expenses: List<Expense>): String {
        val builder = StringBuilder()
        builder.append('\uFEFF')
        builder.append("Fecha,Comercio,Categoria,Proyecto,Moneda,Subtotal,IVA_Impuestos,Total,Deducible,Origen,Conceptos,Notas\n")

        for (expense in expenses) {
            val row = listOf(
                expense.receiptDate,
                expense.merchantName,
                expense.parsedCategory.labelEs,
                expense.projectTag.orEmpty(),
                expense.currency,
                String.format(Locale.US, "%.2f", expense.subtotalAmount),
                String.format(Locale.US, "%.2f", expense.taxAmount),
                String.format(Locale.US, "%.2f", expense.totalAmount),
                if (expense.deductible) "Si" else "No",
                if (expense.parsedSource == ExpenseSource.AI_SCAN) "Escaneo IA" else "Manual",
                expense.lineItemsSummary.joinToString(" | "),
                expense.notes.orEmpty()
            ).joinToString(",") { escapeCsv(it) }
            builder.append(row).append('\n')
        }
        return builder.toString()
    }

    suspend fun exportToCsv(
        context: Context,
        expenses: List<Expense>,
        fileLabel: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val safeLabel = fileLabel.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "todos" }
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val csvFile = File(exportsDir, "ticketflow_gastos_${safeLabel}.csv")

            csvFile.writeText(buildCsvContent(expenses), Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                csvFile
            )
            Result.success(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportToPdf(
        context: Context,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot,
        fileLabel: String
    ): Result<Uri> = PdfReportExporter.exportToPdf(context, expenses, summary, filters, fileLabel)

    suspend fun saveToLocalUri(
        context: Context,
        targetUri: Uri,
        format: ExportFormat,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot
    ): Result<Unit> = saveToLocalUriWithPdfTarget(
        context = context,
        targetUri = targetUri,
        format = format,
        expenses = expenses,
        summary = summary,
        filters = filters
    )

    internal suspend fun saveToLocalUriWithPdfTarget(
        context: Context,
        targetUri: Uri,
        format: ExportFormat,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot,
        pdfTargetFactory: () -> PdfDocumentTarget = ::AndroidPdfDocumentTarget
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val outputStream = context.contentResolver.openOutputStream(targetUri)
                ?: return@withContext Result.failure(IllegalStateException("No se pudo abrir la ubicación elegida."))
            outputStream.use { out ->
                when (format) {
                    ExportFormat.CSV -> {
                        out.write(buildCsvContent(expenses).toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                    ExportFormat.PDF -> {
                        PdfReportExporter.writePdfToStream(
                            out = out,
                            expenses = expenses,
                            summary = summary,
                            filters = filters,
                            targetFactory = pdfTargetFactory
                        ).getOrThrow()
                        out.flush()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun isValidIsoDate(value: String): Boolean {
        val trimmed = value.trim()
        if (!Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$").matches(trimmed)) return false
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
            }
            parser.parse(trimmed) != null
        } catch (_: Exception) {
            false
        }
    }

    fun parseDecimalAmount(raw: String): Double? =
        raw.trim().replace(",", ".").toDoubleOrNull()

    private fun escapeCsv(value: String): String {
        val cleaned = value.replace("\r", " ").replace("\n", " ")
        val trimmedStart = cleaned.trimStart()
        val formulaSafe = if (
            trimmedStart.startsWith("=") ||
            trimmedStart.startsWith("+") ||
            trimmedStart.startsWith("-") ||
            trimmedStart.startsWith("@") ||
            cleaned.startsWith("\t")
        ) {
            "'$cleaned"
        } else {
            cleaned
        }
        return if (formulaSafe.contains(",") || formulaSafe.contains("\"") || formulaSafe.contains(";")) {
            "\"${formulaSafe.replace("\"", "\"\"")}\""
        } else {
            formulaSafe
        }
    }

    fun sumTotalsByCurrency(expenses: List<Expense>, monthKey: String? = null): Map<String, Double> {
        val target = if (monthKey.isNullOrBlank()) {
            expenses
        } else {
            expenses.filter { it.monthKey == monthKey }
        }
        return target
            .groupBy { expense ->
                CurrencyCatalog.normalizeCode(expense.currency)
                    .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
            }
            .mapValues { (_, list) ->
                roundTwoDecimals(list.sumOf { it.totalAmount.coerceAtLeast(0.0) })
            }
    }

    private fun roundTwoDecimals(value: Double): Double =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
}
