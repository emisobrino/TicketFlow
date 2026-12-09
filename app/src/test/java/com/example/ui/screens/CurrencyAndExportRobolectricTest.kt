package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CategoryBreakdown
import com.example.data.model.CurrencySummary
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.example.data.model.ExpenseSummary
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.ExportFormat
import com.example.data.preferences.UserPreferences
import com.example.data.repository.PdfDocumentTarget
import com.example.data.repository.PdfPageCanvas
import com.example.data.repository.PdfReportExporter
import com.example.testutil.clearFileProviderCache
import com.example.ui.components.CategoryDonutChartCard
import com.example.ui.components.MonthlySpendingLimitCard
import com.example.ui.theme.TicketFlowTheme
import com.example.ui.viewmodel.DashboardViewData
import com.example.ui.viewmodel.ExpenseFilters
import com.example.ui.viewmodel.ExpensesUiState
import com.example.ui.viewmodel.MonthlySpendingLimitStatus
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import com.example.data.model.RecurringBillReminder
import com.example.data.model.RecurringReminderStatus
import com.example.data.repository.ExpenseDataSupport
import com.example.ui.components.RecurringRemindersCard
import com.example.ui.viewmodel.DeductibleFilter
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CurrencyAndExportRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUpFileProvider() {
        clearFileProviderCache()
    }

    @After
    fun tearDownFileProvider() {
        clearFileProviderCache()
    }

    @Test
    fun `UT-21 ReceiptReviewForm preserves historical out-of-catalog currency and shows Favorites before All in M3 dropdown`() {
        var savedDraft: ExpenseDraftInput? = null
        val historicalDraft = ExpenseDraftInput(
            merchantName = "Hardware Toronto",
            totalAmount = 120.0,
            taxAmount = 15.6,
            subtotalAmount = 104.4,
            currency = "CAD",
            category = ExpenseCategory.TOOLS,
            receiptDate = "2026-11-28",
            projectTag = "",
            deductible = true,
            notes = "",
            lineItemsSummary = emptyList(),
            source = ExpenseSource.MANUAL
        )

        composeRule.setContent {
            TicketFlowTheme {
                ReceiptReviewForm(
                    initialDraft = historicalDraft,
                    previewUri = null,
                    isEditing = true,
                    isSaving = false,
                    favoriteCurrencies = setOf("UYU"),
                    onSave = { savedDraft = it }
                )
            }
        }

        // Historical CAD code is preserved initially
        composeRule.onNodeWithText("CAD — Código conservado").assertIsDisplayed()

        // Open Material 3 dropdown
        composeRule.onNodeWithTag("form_currency_dropdown").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Favorites header and UYU option + All header and historical CAD option exist
        composeRule.onNodeWithTag("currency_dropdown_favorites_header").assertExists()
        composeRule.onNodeWithTag("currency_option_UYU").assertExists()
        composeRule.onNodeWithTag("currency_dropdown_all_header").assertExists()
        composeRule.onNodeWithTag("currency_option_CAD").assertExists()

        // Save without changing keeps CAD
        composeRule.onNodeWithTag("currency_option_CAD").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("form_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("CAD", savedDraft?.currency)

        // Now change currency to UYU from Favorites
        composeRule.onNodeWithTag("form_currency_dropdown").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("currency_option_UYU").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("form_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("UYU", savedDraft?.currency)
    }

    @Test
    fun `UT-22 exportToPdf generates non-empty paginated PDF via FileProvider with pdf extension and MIME`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val expenses = (1..45).map { idx ->
            val currency = if (idx % 2 == 0) "USD" else "UYU"
            Expense(
                id = "pdf_$idx",
                userId = "u1",
                merchantName = "Comercio $idx",
                totalAmount = 50.0,
                taxAmount = 5.0,
                subtotalAmount = 45.0,
                currency = currency,
                category = ExpenseCategory.SERVICES.name,
                receiptDate = "2026-11-28",
                monthKey = "2026-11",
                projectTag = "Obra $idx",
                deductible = true,
                notes = "Nota $idx",
                lineItemsSummary = listOf("Item $idx"),
                source = ExpenseSource.MANUAL.name
            )
        }
        val summary = ExpenseSummary(
            receiptCount = expenses.size,
            currencySummaries = listOf(
                CurrencySummary(
                    currency = "UYU",
                    totalSpent = 1150.0,
                    totalTax = 115.0,
                    deductibleTotal = 1150.0,
                    nonDeductibleTotal = 0.0,
                    deductibleRatio = 1.0f,
                    receiptCount = 23,
                    categories = listOf(CategoryBreakdown(ExpenseCategory.SERVICES, "UYU", 1150.0, 23, 1.0f))
                ),
                CurrencySummary(
                    currency = "USD",
                    totalSpent = 1100.0,
                    totalTax = 110.0,
                    deductibleTotal = 1100.0,
                    nonDeductibleTotal = 0.0,
                    deductibleRatio = 1.0f,
                    receiptCount = 22,
                    categories = listOf(CategoryBreakdown(ExpenseCategory.SERVICES, "USD", 1100.0, 22, 1.0f))
                )
            )
        )

        val recordedPages = mutableListOf<List<String>>()
        val target = object : PdfDocumentTarget {
            private var currentLines = mutableListOf<String>()
            private var closed = false

            override fun startPage(width: Int, height: Int, pageNumber: Int): PdfPageCanvas {
                assertEquals(595, width)
                assertEquals(842, height)
                currentLines = mutableListOf()
                return object : PdfPageCanvas {
                    override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                        currentLines.add(text)
                    }
                    override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) = Unit
                    override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) = Unit
                }
            }

            override fun finishPage() {
                recordedPages.add(currentLines.toList())
            }

            override fun writeTo(out: OutputStream) {
                val payload = buildString {
                    appendLine("%PDF-1.4")
                    recordedPages.forEachIndexed { idx, lines ->
                        appendLine("% Page ${idx + 1}")
                        lines.forEach { appendLine(it) }
                    }
                    appendLine("%%EOF")
                }
                out.write(payload.toByteArray(Charsets.UTF_8))
            }

            override fun close() {
                closed = true
            }
        }

        val result = PdfReportExporter.exportToPdf(
            context = context,
            expenses = expenses,
            summary = summary,
            filters = ExportFilterSnapshot(
                periodLabel = "Nov 2026",
                categoryLabel = "Servicios",
                onlyDeductible = true
            ),
            fileLabel = "2026-11",
            targetFactory = { target }
        )
        assertTrue(
            "PDF export failed: ${result.exceptionOrNull()?.stackTraceToString()}",
            result.isSuccess
        )
        val uri = result.getOrThrow()
        assertTrue(uri.toString().endsWith("ticketflow_gastos_2026-11.pdf"))
        assertEquals("application/pdf", context.contentResolver.getType(uri))

        val fileText = context.contentResolver.openInputStream(uri)!!.use {
            it.readBytes().decodeToString()
        }
        assertTrue(fileText.startsWith("%PDF-"))
        assertTrue("Expected multiple pages for 45 expenses, got ${recordedPages.size}", recordedPages.size >= 2)
        val allLines = recordedPages.flatten()
        assertTrue(allLines.any { it.contains("Filtros aplicados") })
        assertTrue(allLines.any { it.contains("Periodo: Nov 2026") && it.contains("Categoría: Servicios") })
        assertTrue(allLines.any { it.contains("Totales por moneda (sin conversión)") })
        assertTrue(allLines.any { it.contains("UYU 1150.00") })
        assertTrue(allLines.any { it.contains("USD 1100.00") })
        assertTrue(allLines.any { it.contains("Comercio 1") })
        assertTrue(allLines.any { it.contains("Comercio 45") })
        assertTrue(allLines.any { it.contains("Página 1") })
        assertTrue(allLines.any { it.contains("Página 2") })
    }

    @Test
    fun `UT-23 ReportsScreen starts with preferred format and allows one-off format override`() {
        val sample = Expense(
            id = "r1",
            userId = "u1",
            merchantName = "Tienda",
            totalAmount = 100.0,
            taxAmount = 16.0,
            subtotalAmount = 84.0,
            currency = "USD",
            category = ExpenseCategory.SERVICES.name,
            receiptDate = "2026-11-28",
            monthKey = "2026-11",
            deductible = true
        )
        val data = DashboardViewData(
            uiState = ExpensesUiState.Success(listOf(sample)),
            filteredExpenses = listOf(sample),
            availableMonths = listOf("2026-11"),
            summary = ExpenseSummary(
                receiptCount = 1,
                currencySummaries = listOf(
                    CurrencySummary(
                        currency = "USD",
                        totalSpent = 100.0,
                        totalTax = 16.0,
                        deductibleTotal = 100.0,
                        nonDeductibleTotal = 0.0,
                        deductibleRatio = 1.0f,
                        receiptCount = 1,
                        categories = listOf(CategoryBreakdown(ExpenseCategory.SERVICES, "USD", 100.0, 1, 1.0f))
                    )
                )
            ),
            filters = ExpenseFilters()
        )
        val exportedFormats = mutableListOf<ExportFormat>()

        composeRule.setContent {
            TicketFlowTheme {
                ReportsScreen(
                    data = data,
                    preferredExportFormat = ExportFormat.PDF,
                    onExport = { exportedFormats.add(it) },
                    onScanClick = {}
                )
            }
        }

        // Initial export uses saved preferred format = PDF
        composeRule.onNodeWithTag("export_report_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(ExportFormat.PDF), exportedFormats)

        // One-off toggle to CSV
        composeRule.onNodeWithTag("report_format_CSV").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_report_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(ExportFormat.PDF, ExportFormat.CSV), exportedFormats)
    }

    @Test
    fun `UT-24 SettingsScreen exposes currency dropdown with pre-selected default, Favorites first, export format, and preference reset`() {
        var resetCalled = false
        var selectedCurrency = "USD"
        var selectedFormat = ExportFormat.CSV

        composeRule.setContent {
            TicketFlowTheme {
                SettingsScreen(
                    sessionLabel = "Prueba Local",
                    isLocalTest = true,
                    preferences = UserPreferences(
                        defaultCurrency = "USD",
                        favoriteCurrencies = setOf("UYU"),
                        preferredExportFormat = ExportFormat.CSV
                    ),
                    onSelectDefaultCurrency = { selectedCurrency = it },
                    onToggleFavoriteCurrency = {},
                    onSelectExportFormat = { selectedFormat = it },
                    onResetPreferences = { resetCalled = true },
                    onBack = {}
                )
            }
        }

        // Scroll to Currency Dropdown and confirm default USD is already populated
        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_currency_card"))
        composeRule.onNodeWithTag("settings_currency_dropdown").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("USD — Dólar estadounidense").assertIsDisplayed()

        // Expand dropdown -> exposes Favoritas first, then Todas, and selects UYU
        composeRule.onNodeWithTag("settings_currency_dropdown").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_favorites_section").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_all_section").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_fav_currency_UYU").performClick()
        composeRule.waitForIdle()
        assertEquals("UYU", selectedCurrency)

        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_export_format_card"))
        composeRule.onNodeWithTag("settings_format_PDF").performScrollTo().performClick()
        assertEquals(ExportFormat.PDF, selectedFormat)

        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_reset_button"))
        composeRule.onNodeWithTag("settings_reset_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_reset_confirm_button").performClick()
        composeRule.waitForIdle()
        assertTrue(resetCalled)
    }

    @Test
    fun `UT-26 DashboardScreen renders current-month category donut chart with multi-currency switch and category toggle`() {
        val toggledCategories = mutableListOf<ExpenseCategory>()
        val novSummary = ExpenseSummary(
            receiptCount = 3,
            currencySummaries = listOf(
                CurrencySummary(
                    currency = "USD",
                    totalSpent = 200.0,
                    totalTax = 20.0,
                    deductibleTotal = 200.0,
                    nonDeductibleTotal = 0.0,
                    deductibleRatio = 1.0f,
                    receiptCount = 2,
                    categories = listOf(
                        CategoryBreakdown(ExpenseCategory.SERVICES, "USD", 150.0, 1, 0.75f),
                        CategoryBreakdown(ExpenseCategory.FUEL, "USD", 50.0, 1, 0.25f)
                    )
                ),
                CurrencySummary(
                    currency = "UYU",
                    totalSpent = 400.0,
                    totalTax = 40.0,
                    deductibleTotal = 0.0,
                    nonDeductibleTotal = 400.0,
                    deductibleRatio = 0.0f,
                    receiptCount = 1,
                    categories = listOf(
                        CategoryBreakdown(ExpenseCategory.MEALS, "UYU", 400.0, 1, 1.0f)
                    )
                )
            )
        )
        val sampleExpense = Expense(
            id = "e1",
            userId = "u1",
            merchantName = "UTE Energia",
            totalAmount = 150.0,
            taxAmount = 15.0,
            subtotalAmount = 135.0,
            currency = "USD",
            category = ExpenseCategory.SERVICES.name,
            receiptDate = "2026-11-28",
            monthKey = "2026-11"
        )
        val data = DashboardViewData(
            uiState = ExpensesUiState.Success(listOf(sampleExpense)),
            filteredExpenses = listOf(sampleExpense),
            availableMonths = listOf("2026-11"),
            summary = novSummary,
            filters = ExpenseFilters(),
            currentMonthKey = "2026-11",
            currentMonthSummary = novSummary
        )

        composeRule.setContent {
            TicketFlowTheme(darkTheme = true) {
                DashboardScreen(
                    data = data,
                    onSelectMonth = {},
                    onToggleCategory = { toggledCategories.add(it) },
                    onExpenseClick = {},
                    onScanClick = {},
                    onViewAllExpenses = {}
                )
            }
        }

        composeRule.onNodeWithTag("dashboard_list")
            .performScrollToNode(hasTestTag("current_month_donut_card"))
        composeRule.onNodeWithTag("current_month_donut_card").assertExists()

        composeRule.onNodeWithTag("dashboard_list")
            .performScrollToNode(hasTestTag("current_month_donut_canvas"))
        composeRule.onNodeWithTag("current_month_donut_canvas").assertIsDisplayed()

        composeRule.onNodeWithTag("dashboard_list")
            .performScrollToNode(hasTestTag("donut_legend_row_SERVICES"))
        composeRule.onNodeWithTag("donut_legend_row_SERVICES").assertIsDisplayed()
        composeRule.onNodeWithTag("donut_legend_row_FUEL").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("75%").assertExists()
        composeRule.onNodeWithText("25%").assertExists()

        // Tap legend row toggles category filter
        composeRule.onNodeWithTag("donut_legend_row_SERVICES").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(ExpenseCategory.SERVICES), toggledCategories)

        // Switch donut currency to UYU without mixing USD
        composeRule.onNodeWithTag("dashboard_list")
            .performScrollToNode(hasTestTag("donut_currency_chip_UYU"))
        composeRule.onNodeWithTag("donut_currency_chip_UYU").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_list")
            .performScrollToNode(hasTestTag("donut_legend_row_MEALS"))
        composeRule.onNodeWithTag("donut_legend_row_MEALS").assertIsDisplayed()
        composeRule.onNodeWithText("100%").assertExists()
    }

    @Test
    fun `UT-27 CategoryDonutChartCard displays friendly empty state when current month has no expenses`() {
        composeRule.setContent {
            TicketFlowTheme(darkTheme = true) {
                CategoryDonutChartCard(
                    currentMonthKey = "2026-11",
                    currentMonthSummary = ExpenseSummary(),
                    selectedCategory = null,
                    onCategoryClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("current_month_donut_empty").assertIsDisplayed()
    }

    @Test
    fun `UT-34 saveToLocalUri writes CSV and PDF directly to chosen local URI with custom title`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val outDir = File(context.cacheDir, "local_save_test").apply { mkdirs() }
        val expense = Expense(
            id = "loc_1",
            userId = "u1",
            merchantName = "UTE Energia",
            totalAmount = 1450.0,
            taxAmount = 260.0,
            subtotalAmount = 1190.0,
            currency = "UYU",
            category = ExpenseCategory.SERVICES.name,
            receiptDate = "2026-11-28",
            monthKey = "2026-11",
            deductible = true,
            source = ExpenseSource.AI_SCAN.name
        )
        val summary = ExpenseSummary(
            receiptCount = 1,
            currencySummaries = listOf(
                CurrencySummary(
                    currency = "UYU",
                    totalSpent = 1450.0,
                    totalTax = 260.0,
                    deductibleTotal = 1450.0,
                    nonDeductibleTotal = 0.0,
                    deductibleRatio = 1.0f,
                    receiptCount = 1,
                    categories = listOf(CategoryBreakdown(ExpenseCategory.SERVICES, "UYU", 1450.0, 1, 1.0f))
                )
            )
        )
        val snapshot = ExportFilterSnapshot(
            periodLabel = "Nov 2026",
            categoryLabel = "Servicios",
            onlyDeductible = true,
            reportTitle = "Informe Mensual UTE",
            deductibleLabel = "Deducibles"
        )

        val csvFile = File(outDir, "reporte_local.csv")
        val csvResult = ExpenseDataSupport.saveToLocalUri(
            context = context,
            targetUri = Uri.fromFile(csvFile),
            format = ExportFormat.CSV,
            expenses = listOf(expense),
            summary = summary,
            filters = snapshot
        )
        assertTrue(csvResult.isSuccess)
        val csvText = csvFile.readText(Charsets.UTF_8)
        assertTrue(csvText.contains("UTE Energia"))
        assertTrue(csvText.contains("Servicios"))

        val pdfFile = File(outDir, "reporte_local.pdf")
        val recordedPdfText = mutableListOf<String>()
        val pdfTarget = object : PdfDocumentTarget {
            override fun startPage(width: Int, height: Int, pageNumber: Int): PdfPageCanvas {
                return object : PdfPageCanvas {
                    override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                        recordedPdfText.add(text)
                    }
                    override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) = Unit
                    override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) = Unit
                }
            }
            override fun finishPage() = Unit
            override fun writeTo(out: OutputStream) {
                val content = "%PDF-1.4\n" + recordedPdfText.joinToString("\n") + "\n%%EOF\n"
                out.write(content.toByteArray(Charsets.UTF_8))
            }
            override fun close() = Unit
        }
        val pdfResult = ExpenseDataSupport.saveToLocalUriWithPdfTarget(
            context = context,
            targetUri = Uri.fromFile(pdfFile),
            format = ExportFormat.PDF,
            expenses = listOf(expense),
            summary = summary,
            filters = snapshot,
            pdfTargetFactory = { pdfTarget }
        )
        assertTrue(
            "Local PDF save failed: ${pdfResult.exceptionOrNull()?.stackTraceToString()}",
            pdfResult.isSuccess
        )
        val writtenPdf = pdfFile.readBytes().decodeToString()
        assertTrue(writtenPdf.startsWith("%PDF-"))
        assertTrue(writtenPdf.contains("Informe Mensual UTE"))
        assertTrue(writtenPdf.contains("UTE Energia"))
    }

    @Test
    fun `UT-35 ReportsScreen previews report internally with editable title and saves locally, ExpensesScreen opens filters sheet`() {
        val sample = Expense(
            id = "rep_1",
            userId = "u1",
            merchantName = "Antel Fibra",
            totalAmount = 1890.0,
            taxAmount = 340.0,
            subtotalAmount = 1550.0,
            currency = "UYU",
            category = ExpenseCategory.SERVICES.name,
            receiptDate = "2026-11-28",
            monthKey = "2026-11",
            deductible = true
        )
        val data = DashboardViewData(
            uiState = ExpensesUiState.Success(listOf(sample)),
            filteredExpenses = listOf(sample),
            availableMonths = listOf("2026-11"),
            availableCurrencies = listOf("UYU"),
            summary = ExpenseSummary(
                receiptCount = 1,
                currencySummaries = listOf(
                    CurrencySummary(
                        currency = "UYU",
                        totalSpent = 1890.0,
                        totalTax = 340.0,
                        deductibleTotal = 1890.0,
                        nonDeductibleTotal = 0.0,
                        deductibleRatio = 1.0f,
                        receiptCount = 1,
                        categories = listOf(CategoryBreakdown(ExpenseCategory.SERVICES, "UYU", 1890.0, 1, 1.0f))
                    )
                )
            ),
            filters = ExpenseFilters()
        )
        val savedLocally = mutableListOf<Pair<ExportFormat, String>>()

        composeRule.setContent {
            TicketFlowTheme {
                ReportsScreen(
                    data = data,
                    preferredExportFormat = ExportFormat.CSV,
                    onExport = {},
                    onSaveLocal = { format, title -> savedLocally.add(format to title) },
                    onScanClick = {}
                )
            }
        }

        // Edit custom report title
        composeRule.onNodeWithTag("report_title_input").performTextClearance()
        composeRule.onNodeWithTag("report_title_input").performTextInput("Cierre Noviembre UTE")
        composeRule.waitForIdle()

        // Open internal report preview before exporting
        composeRule.onNodeWithTag("preview_report_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("report_preview_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("preview_report_title").assertIsDisplayed()
        composeRule.onNodeWithTag("preview_structured_list")
            .performScrollToNode(hasText("Antel Fibra"))
        composeRule.onNodeWithText("Antel Fibra").assertIsDisplayed()

        // Switch to raw CSV view inside preview
        composeRule.onNodeWithTag("preview_mode_document").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_csv_lines_list").assertIsDisplayed()

        // Trigger local save directly from inside preview dialog
        composeRule.onNodeWithTag("preview_save_local_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(ExportFormat.CSV to "Cierre Noviembre UTE"), savedLocally)
    }

    @Test
    fun `UT-36 ExpensesScreen opens extended filters bottom sheet and triggers new category and deductibility filters`() {
        val toggledCategories = mutableListOf<ExpenseCategory>()
        val selectedDeductible = mutableListOf<DeductibleFilter>()
        val sample = Expense(
            id = "e_rent",
            userId = "u1",
            merchantName = "Alquiler Oficina",
            totalAmount = 1200.0,
            taxAmount = 0.0,
            subtotalAmount = 1200.0,
            currency = "USD",
            category = ExpenseCategory.RENT.name,
            receiptDate = "2026-11-28",
            monthKey = "2026-11",
            deductible = false
        )
        val data = DashboardViewData(
            uiState = ExpensesUiState.Success(listOf(sample)),
            filteredExpenses = listOf(sample),
            availableMonths = listOf("2026-11"),
            availableCurrencies = listOf("USD", "UYU"),
            summary = ExpenseSummary(),
            filters = ExpenseFilters()
        )

        composeRule.setContent {
            TicketFlowTheme {
                ExpensesScreen(
                    data = data,
                    selectedExpense = null,
                    isWideLayout = false,
                    onSearchChange = {},
                    onToggleCategory = { toggledCategories.add(it) },
                    onToggleDeductible = {},
                    onSelectDeductibleFilter = { selectedDeductible.add(it) },
                    onClearFilters = {},
                    onExpenseClick = {},
                    onEditExpense = {},
                    onDeleteExpense = {},
                    onScanClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("open_filters_sheet_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sheet_deductible_NON_DEDUCTIBLE_ONLY").performScrollTo().performClick()
        composeRule.onNodeWithTag("sheet_category_RENT").performScrollTo().performClick()
        composeRule.onNodeWithTag("sheet_category_CARD_PAYMENT").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(DeductibleFilter.NON_DEDUCTIBLE_ONLY), selectedDeductible)
        assertEquals(listOf(ExpenseCategory.RENT, ExpenseCategory.CARD_PAYMENT), toggledCategories)
    }

    @Test
    fun `UT-37 ReportsScreen renders Compartir PDF and Guardar local unclipped on 360dp compact phone width`() {
        val sample = Expense(
            id = "e_btn",
            userId = "u1",
            merchantName = "Antel",
            totalAmount = 950.0,
            taxAmount = 171.0,
            subtotalAmount = 779.0,
            currency = "UYU",
            category = ExpenseCategory.SERVICES.name,
            receiptDate = "2026-11-28",
            monthKey = "2026-11",
            deductible = true
        )
        val data = DashboardViewData(
            uiState = ExpensesUiState.Success(listOf(sample)),
            filteredExpenses = listOf(sample),
            availableMonths = listOf("2026-11"),
            availableCurrencies = listOf("UYU"),
            summary = ExpenseSummary(
                receiptCount = 1,
                currencySummaries = listOf(
                    CurrencySummary(
                        currency = "UYU",
                        totalSpent = 950.0,
                        totalTax = 171.0,
                        deductibleTotal = 950.0,
                        nonDeductibleTotal = 0.0,
                        deductibleRatio = 1.0f,
                        receiptCount = 1,
                        categories = listOf(CategoryBreakdown(ExpenseCategory.SERVICES, "UYU", 950.0, 1, 1.0f))
                    )
                )
            ),
            filters = ExpenseFilters()
        )

        composeRule.setContent {
            TicketFlowTheme {
                Box(modifier = Modifier.width(360.dp)) {
                    ReportsScreen(
                        data = data,
                        preferredExportFormat = ExportFormat.PDF,
                        onExport = {},
                        onScanClick = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_report_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("save_local_report_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("export_report_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Compartir PDF").assertIsDisplayed()
        composeRule.onNodeWithText("Guardar local").assertIsDisplayed()
    }

    @Test
    fun `UT-39 MonthlySpendingLimitCard displays progress bar, exceeded state, and updates limit via dialog`() {
        var updatedLimit: Double? = null
        val statusState = androidx.compose.runtime.mutableStateOf(
            MonthlySpendingLimitStatus(
                monthKey = "2026-11",
                currency = "UYU",
                spentAmount = 30_000.0,
                limitAmount = 25_000.0
            )
        )

        composeRule.setContent {
            TicketFlowTheme {
                MonthlySpendingLimitCard(
                    status = statusState.value,
                    onUpdateLimit = { newLimit ->
                        updatedLimit = newLimit
                        statusState.value = statusState.value.copy(limitAmount = newLimit)
                    }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("monthly_spending_limit_card").assertIsDisplayed()
        composeRule.onNodeWithTag("monthly_spending_limit_progress").assertIsDisplayed()
        composeRule.onNodeWithText("120%").assertIsDisplayed()
        composeRule.onNodeWithText("Límite superado").assertIsDisplayed()

        // Edit limit via inline dialog
        composeRule.onNodeWithTag("edit_monthly_limit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("monthly_limit_input").performTextClearance()
        composeRule.onNodeWithTag("monthly_limit_input").performTextInput("40000")
        composeRule.onNodeWithTag("save_monthly_limit_button").performClick()
        composeRule.waitForIdle()

        assertEquals(40_000.0, updatedLimit ?: 0.0, 0.001)
        composeRule.onNodeWithText("75%").assertIsDisplayed()
        composeRule.onNodeWithText("En presupuesto").assertIsDisplayed()
    }

    @Test
    fun `UT-41 ExpensesScreen renders top search bar for store name or date with clear action and date picker dialog`() {
        val searchState = androidx.compose.runtime.mutableStateOf("")
        val sample = Expense(
            id = "e_search",
            userId = "u1",
            merchantName = "Tienda Inglesa",
            totalAmount = 780.0,
            taxAmount = 140.0,
            subtotalAmount = 640.0,
            currency = "UYU",
            category = ExpenseCategory.MEALS.name,
            receiptDate = "2026-11-28",
            monthKey = "2026-11",
            deductible = false
        )

        composeRule.setContent {
            val currentQuery = searchState.value
            val filtered = if (currentQuery.isBlank()) {
                listOf(sample)
            } else {
                listOf(sample).filter {
                    it.merchantName.contains(currentQuery, ignoreCase = true) ||
                        it.receiptDate.contains(currentQuery, ignoreCase = true)
                }
            }
            TicketFlowTheme {
                ExpensesScreen(
                    data = DashboardViewData(
                        uiState = ExpensesUiState.Success(listOf(sample)),
                        filteredExpenses = filtered,
                        availableMonths = listOf("2026-11"),
                        availableCurrencies = listOf("UYU"),
                        summary = ExpenseSummary(),
                        filters = ExpenseFilters(searchQuery = currentQuery)
                    ),
                    selectedExpense = null,
                    isWideLayout = false,
                    onSearchChange = { searchState.value = it },
                    onToggleCategory = {},
                    onToggleDeductible = {},
                    onClearFilters = { searchState.value = "" },
                    onExpenseClick = {},
                    onEditExpense = {},
                    onDeleteExpense = {},
                    onScanClick = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expenses_search_input").assertIsDisplayed()
        composeRule.onNodeWithText("Buscar por comercio o fecha").assertIsDisplayed()
        composeRule.onNodeWithTag("expenses_search_date_picker_button").assertIsDisplayed()
        composeRule.onNodeWithTag("expenses_search_clear_button").assertDoesNotExist()

        // Type store name into top search bar -> clear button appears and receipt stays visible
        composeRule.onNodeWithTag("expenses_search_input").performTextInput("Inglesa")
        composeRule.waitForIdle()
        assertEquals("Inglesa", searchState.value)
        composeRule.onNodeWithTag("expenses_search_clear_button").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_card_e_search").assertIsDisplayed()

        // Click clear button -> resets search query to empty and hides clear icon
        composeRule.onNodeWithTag("expenses_search_clear_button").performClick()
        composeRule.waitForIdle()
        assertEquals("", searchState.value)
        composeRule.onNodeWithTag("expenses_search_clear_button").assertDoesNotExist()

        // Open calendar date picker dialog from search bar trailing action
        composeRule.onNodeWithTag("expenses_search_date_picker_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expenses_date_picker_confirm").assertIsDisplayed()
    }

    @Test
    fun `UT-68 Compact 360dp phone width renders attachment, save, and recurring action buttons single-line and unclipped`() {
        val sample = Expense(
            id = "rec_360",
            userId = "u1",
            merchantName = "Antel Fibra Empresarial",
            totalAmount = 1950.0,
            taxAmount = 351.0,
            subtotalAmount = 1599.0,
            currency = "UYU",
            category = ExpenseCategory.SERVICES.name,
            receiptDate = "2026-10-12",
            monthKey = "2026-10",
            recurring = true,
            dueDayOfMonth = 12
        )
        val reminder = RecurringBillReminder(
            templateExpense = sample,
            merchantName = sample.merchantName,
            category = ExpenseCategory.SERVICES,
            currency = "UYU",
            estimatedAmount = 1950.0,
            taxAmount = 351.0,
            subtotalAmount = 1599.0,
            dueDayOfMonth = 12,
            effectiveDueDayThisMonth = 12,
            dueDateIsoThisMonth = "2026-11-12",
            daysUntilDue = 1,
            status = RecurringReminderStatus.DUE_SOON
        )
        val draft = ExpenseDraftInput(
            merchantName = "Tienda",
            totalAmount = 500.0,
            taxAmount = 90.0,
            subtotalAmount = 410.0,
            currency = "UYU",
            category = ExpenseCategory.SERVICES,
            receiptDate = "2026-11-28",
            projectTag = "",
            deductible = true,
            notes = "",
            lineItemsSummary = emptyList(),
            source = ExpenseSource.MANUAL
        )

        composeRule.setContent {
            TicketFlowTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp).height(800.dp)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        RecurringRemindersCard(
                            reminders = listOf(reminder),
                            onQuickRegister = {},
                            onEditAndRegister = {}
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            ReceiptReviewForm(
                                initialDraft = draft,
                                previewUri = null,
                                isEditing = false,
                                isSaving = false,
                                onSave = {}
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val assertSingleLineUnclipped = { tag: String, label: String, needsScroll: Boolean ->
            val finder = composeRule.onNodeWithTag(tag)
            if (needsScroll) {
                finder.performScrollTo()
            }
            val buttonNode = finder
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
                .fetchSemanticsNode()

            val node = composeRule.onNodeWithText(label, useUnmergedTree = true)
                .assertIsDisplayed()
                .fetchSemanticsNode()
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.first()
            assertEquals("Expected single line for '$label'", 1, layout.lineCount)
            assertFalse("Expected no vertical clipping for '$label'", layout.didOverflowHeight)

            val buttonBounds = buttonNode.boundsInRoot
            val textBounds = node.boundsInRoot
            assertTrue(
                "Expected '$label' horizontally inside button ($textBounds vs $buttonBounds)",
                textBounds.left >= buttonBounds.left && textBounds.right <= buttonBounds.right
            )
            assertTrue(
                "Expected '$label' vertically inside button ($textBounds vs $buttonBounds)",
                textBounds.top >= buttonBounds.top && textBounds.bottom <= buttonBounds.bottom
            )
        }

        assertSingleLineUnclipped("recurring_register_rec_360", "Registrar", false)
        assertSingleLineUnclipped("form_attach_gallery_button", "Adjuntar foto", true)
        assertSingleLineUnclipped("form_attach_pdf_button", "Adjuntar PDF", true)
        assertSingleLineUnclipped("form_save_button", "Guardar gasto", true)
    }
}
