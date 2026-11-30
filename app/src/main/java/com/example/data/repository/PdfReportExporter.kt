package com.example.data.repository

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.CurrencyCatalog
import com.example.data.model.Expense
import com.example.data.model.ExpenseSource
import com.example.data.model.ExpenseSummary
import com.example.data.model.ExportFilterSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal interface PdfPageCanvas {
    fun drawText(text: String, x: Float, y: Float, paint: Paint)
    fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint)
    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint)
}

internal interface PdfDocumentTarget {
    fun startPage(width: Int, height: Int, pageNumber: Int): PdfPageCanvas
    fun finishPage()
    fun writeTo(out: OutputStream)
    fun close()
}

private class AndroidPdfPageCanvas(
    private val canvas: Canvas
) : PdfPageCanvas {
    override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
        canvas.drawText(text, x, y, paint)
    }

    override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
        canvas.drawLine(startX, startY, stopX, stopY, paint)
    }

    override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
        canvas.drawRect(left, top, right, bottom, paint)
    }
}

internal class AndroidPdfDocumentTarget : PdfDocumentTarget {
    private val document = PdfDocument()
    private var currentPage: PdfDocument.Page? = null

    override fun startPage(width: Int, height: Int, pageNumber: Int): PdfPageCanvas {
        val page = document.startPage(
            PdfDocument.PageInfo.Builder(width, height, pageNumber).create()
        )
        currentPage = page
        return AndroidPdfPageCanvas(page.canvas)
    }

    override fun finishPage() {
        currentPage?.let { page ->
            document.finishPage(page)
        }
        currentPage = null
    }

    override fun writeTo(out: OutputStream) {
        document.writeTo(out)
    }

    override fun close() {
        currentPage?.let { page ->
            runCatching { document.finishPage(page) }
            currentPage = null
        }
        runCatching { document.close() }
    }
}

internal object PdfReportExporter {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 40f
    private const val MARGIN_TOP = 44f
    private const val FOOTER_Y = 812f
    private const val CONTENT_BOTTOM_Y = 782f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2f)

    suspend fun exportToPdf(
        context: Context,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot,
        fileLabel: String,
        targetFactory: () -> PdfDocumentTarget = ::AndroidPdfDocumentTarget
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val safeLabel = fileLabel.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "todos" }
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportsDir, "ticketflow_gastos_${safeLabel}.pdf")

            writePdfToFile(
                pdfFile = pdfFile,
                expenses = expenses,
                summary = summary,
                filters = filters,
                targetFactory = targetFactory
            )

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )
            Result.success(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generatePreviewPdfFile(
        context: Context,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot,
        targetFactory: () -> PdfDocumentTarget = ::AndroidPdfDocumentTarget
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val previewFile = File(exportsDir, "ticketflow_preview.pdf")
            writePdfToFile(
                pdfFile = previewFile,
                expenses = expenses,
                summary = summary,
                filters = filters,
                targetFactory = targetFactory
            )
            Result.success(previewFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun writePdfToStream(
        out: OutputStream,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot,
        targetFactory: () -> PdfDocumentTarget = ::AndroidPdfDocumentTarget
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val target = targetFactory()
            try {
                writeDocumentPages(target, expenses, summary, filters)
                target.writeTo(out)
            } finally {
                target.close()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun writePdfToFile(
        pdfFile: File,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot,
        targetFactory: () -> PdfDocumentTarget
    ) {
        val target = targetFactory()
        try {
            writeDocumentPages(target, expenses, summary, filters)
            FileOutputStream(pdfFile).use { out ->
                target.writeTo(out)
            }
        } finally {
            target.close()
        }
    }

    internal fun writeDocumentPages(
        target: PdfDocumentTarget,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot
    ) {
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(11, 93, 66)
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(22, 34, 29)
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(42, 48, 45)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(22, 34, 29)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(98, 108, 104)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(214, 222, 218)
            strokeWidth = 1f
        }
        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(238, 245, 241)
            style = Paint.Style.FILL
        }

        var pageNumber = 1
        var canvas = target.startPage(PAGE_WIDTH, PAGE_HEIGHT, pageNumber)
        var y = MARGIN_TOP

        fun finishAndStartNextPage(continuationHeader: Boolean) {
            canvas.drawLine(MARGIN_X, FOOTER_Y - 14f, PAGE_WIDTH - MARGIN_X, FOOTER_Y - 14f, linePaint)
            canvas.drawText("TicketFlow • Página $pageNumber", MARGIN_X, FOOTER_Y, mutedPaint)
            target.finishPage()

            pageNumber += 1
            canvas = target.startPage(PAGE_WIDTH, PAGE_HEIGHT, pageNumber)
            y = MARGIN_TOP
            if (continuationHeader) {
                canvas.drawText("TicketFlow — Reporte contable (continuación)", MARGIN_X, y, sectionPaint)
                y += 18f
            }
        }

        fun ensureSpace(neededHeight: Float, drawTableHeaderOnBreak: Boolean = false) {
            if (y + neededHeight > CONTENT_BOTTOM_Y) {
                finishAndStartNextPage(continuationHeader = true)
                if (drawTableHeaderOnBreak) {
                    canvas.drawRect(MARGIN_X, y - 10f, PAGE_WIDTH - MARGIN_X, y + 6f, headerBgPaint)
                    drawDetailHeaderRow(canvas, y, boldBodyPaint)
                    y += 16f
                    canvas.drawLine(MARGIN_X, y - 4f, PAGE_WIDTH - MARGIN_X, y - 4f, linePaint)
                    y += 8f
                }
            }
        }

        // Document title & timestamp
        val generatedAt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val customTitle = filters.reportTitle.trim().ifBlank { "Reporte Contable" }
        val fullTitle = if (customTitle.contains("TicketFlow", ignoreCase = true)) {
            customTitle
        } else {
            "TicketFlow — $customTitle"
        }
        canvas.drawText(ellipsize(fullTitle, titlePaint, CONTENT_WIDTH), MARGIN_X, y, titlePaint)
        y += 16f
        canvas.drawText(
            "Generado: $generatedAt  •  Comprobantes incluidos: ${summary.receiptCount}",
            MARGIN_X,
            y,
            mutedPaint
        )
        y += 14f
        canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, linePaint)
        y += 16f

        // Active filters summary
        canvas.drawText("Filtros aplicados", MARGIN_X, y, sectionPaint)
        y += 14f
        val deductibleText = filters.deductibleLabel ?: if (filters.onlyDeductible) "Solo deducibles" else "Todos"
        val filterSummaryLines = buildList {
            add("Periodo: ${filters.periodLabel}   •   Categoría: ${filters.categoryLabel ?: "Todas"}")
            add("Deducibilidad: $deductibleText   •   Búsqueda: ${filters.searchQuery.trim().ifBlank { "Ninguna" }}")
            val extras = listOfNotNull(
                filters.currencyLabel?.let { "Moneda: $it" },
                filters.sourceLabel?.let { "Origen: $it" },
                filters.sortLabel?.let { "Orden: $it" }
            )
            if (extras.isNotEmpty()) {
                add(extras.joinToString("   •   "))
            }
        }
        filterSummaryLines.forEach { line ->
            canvas.drawText(ellipsize(line, bodyPaint, CONTENT_WIDTH), MARGIN_X, y, bodyPaint)
            y += 13f
        }
        y += 8f

        // Currency-grouped totals (no conversions)
        canvas.drawText("Totales por moneda (sin conversión)", MARGIN_X, y, sectionPaint)
        y += 14f

        for (cs in summary.currencySummaries) {
            val catSummary = cs.categories.joinToString("  •  ") { cat ->
                "${cat.category.labelEs}: ${formatAmount(cat.totalAmount, cs.currency)} (${(cat.fraction * 100).toInt()}%)"
            }
            val blockHeight = if (catSummary.isBlank()) 44f else 58f
            ensureSpace(blockHeight)

            canvas.drawRect(MARGIN_X, y - 10f, PAGE_WIDTH - MARGIN_X, y + blockHeight - 14f, headerBgPaint)
            canvas.drawText(
                "${cs.currency} — ${CurrencyCatalog.displayName(cs.currency)} (${cs.receiptCount} ${if (cs.receiptCount == 1) "recibo" else "recibos"})",
                MARGIN_X + 6f,
                y + 1f,
                boldBodyPaint
            )
            y += 14f
            canvas.drawText(
                "Total: ${formatAmount(cs.totalSpent, cs.currency)}   |   IVA: ${formatAmount(cs.totalTax, cs.currency)}   |   Deducible: ${formatAmount(cs.deductibleTotal, cs.currency)} (${(cs.deductibleRatio * 100).toInt()}%)   |   No deducible: ${formatAmount(cs.nonDeductibleTotal, cs.currency)}",
                MARGIN_X + 6f,
                y + 1f,
                bodyPaint
            )
            y += 14f
            if (catSummary.isNotBlank()) {
                canvas.drawText(
                    ellipsize("Categorías: $catSummary", mutedPaint, CONTENT_WIDTH - 12f),
                    MARGIN_X + 6f,
                    y + 1f,
                    mutedPaint
                )
                y += 14f
            }
            y += 6f
        }

        // Detail table
        y += 6f
        ensureSpace(44f)
        canvas.drawText("Detalle de comprobantes (${expenses.size})", MARGIN_X, y, sectionPaint)
        y += 14f
        canvas.drawRect(MARGIN_X, y - 10f, PAGE_WIDTH - MARGIN_X, y + 6f, headerBgPaint)
        drawDetailHeaderRow(canvas, y, boldBodyPaint)
        y += 16f
        canvas.drawLine(MARGIN_X, y - 4f, PAGE_WIDTH - MARGIN_X, y - 4f, linePaint)
        y += 8f

        for (expense in expenses) {
            val hasProjectOrNotes = !expense.projectTag.isNullOrBlank() || !expense.notes.isNullOrBlank()
            val rowHeight = if (hasProjectOrNotes) 26f else 16f
            ensureSpace(rowHeight + 4f, drawTableHeaderOnBreak = true)

            canvas.drawText(expense.receiptDate.take(10), MARGIN_X, y, bodyPaint)
            canvas.drawText(
                ellipsize(expense.merchantName, bodyPaint, 152f),
                MARGIN_X + 64f,
                y,
                boldBodyPaint
            )
            canvas.drawText(
                ellipsize(expense.parsedCategory.labelEs, bodyPaint, 72f),
                MARGIN_X + 222f,
                y,
                bodyPaint
            )
            canvas.drawText(expense.currency.uppercase(Locale.US).take(6), MARGIN_X + 298f, y, bodyPaint)
            canvas.drawText(
                String.format(Locale.US, "%.2f", expense.taxAmount),
                MARGIN_X + 344f,
                y,
                bodyPaint
            )
            canvas.drawText(
                String.format(Locale.US, "%.2f", expense.totalAmount),
                MARGIN_X + 404f,
                y,
                boldBodyPaint
            )
            canvas.drawText(
                if (expense.deductible) "Sí" else "No",
                MARGIN_X + 474f,
                y,
                bodyPaint
            )

            if (hasProjectOrNotes) {
                y += 11f
                val origin = if (expense.parsedSource == ExpenseSource.AI_SCAN) "IA" else "Manual"
                val extra = buildString {
                    append("Origen: $origin")
                    expense.projectTag?.takeIf { it.isNotBlank() }?.let { append(" • Proyecto: $it") }
                    expense.notes?.takeIf { it.isNotBlank() }?.let { append(" • Nota: $it") }
                }
                canvas.drawText(
                    ellipsize(extra, mutedPaint, CONTENT_WIDTH - 64f),
                    MARGIN_X + 64f,
                    y,
                    mutedPaint
                )
            }

            y += 14f
            canvas.drawLine(MARGIN_X, y - 6f, PAGE_WIDTH - MARGIN_X, y - 6f, linePaint)
            y += 2f
        }

        // Final footer
        canvas.drawLine(MARGIN_X, FOOTER_Y - 14f, PAGE_WIDTH - MARGIN_X, FOOTER_Y - 14f, linePaint)
        canvas.drawText("TicketFlow • Página $pageNumber", MARGIN_X, FOOTER_Y, mutedPaint)
        target.finishPage()
    }

    private fun drawDetailHeaderRow(
        canvas: PdfPageCanvas,
        y: Float,
        paint: Paint
    ) {
        canvas.drawText("Fecha", MARGIN_X, y, paint)
        canvas.drawText("Comercio", MARGIN_X + 64f, y, paint)
        canvas.drawText("Categoría", MARGIN_X + 222f, y, paint)
        canvas.drawText("Mon.", MARGIN_X + 298f, y, paint)
        canvas.drawText("IVA", MARGIN_X + 344f, y, paint)
        canvas.drawText("Total", MARGIN_X + 404f, y, paint)
        canvas.drawText("Ded.", MARGIN_X + 474f, y, paint)
    }

    private fun formatAmount(amount: Double, currencyCode: String): String {
        return String.format(Locale.US, "%s %.2f", currencyCode.uppercase(Locale.US), amount)
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        val clean = text.replace("\r", " ").replace("\n", " ").trim()
        if (paint.measureText(clean) <= maxWidth) return clean
        val ellipsis = "…"
        var end = clean.length
        while (end > 1 && paint.measureText(clean.substring(0, end) + ellipsis) > maxWidth) {
            end--
        }
        return clean.substring(0, end) + ellipsis
    }
}
