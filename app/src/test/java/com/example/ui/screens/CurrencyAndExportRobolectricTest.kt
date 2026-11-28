package com.example.ui.screens

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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
import com.example.ui.theme.TicketFlowTheme
import com.example.ui.viewmodel.DashboardViewData
import com.example.ui.viewmodel.ExpenseFilters
import com.example.ui.viewmodel.ExpensesUiState
import android.graphics.Paint
import java.io.OutputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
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
                category = ExpenseCategory.MATERIALS.name,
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
                    categories = listOf(CategoryBreakdown(ExpenseCategory.MATERIALS, "UYU", 1150.0, 23, 1.0f))
                ),
                CurrencySummary(
                    currency = "USD",
                    totalSpent = 1100.0,
                    totalTax = 110.0,
                    deductibleTotal = 1100.0,
                    nonDeductibleTotal = 0.0,
                    deductibleRatio = 1.0f,
                    receiptCount = 22,
                    categories = listOf(CategoryBreakdown(ExpenseCategory.MATERIALS, "USD", 1100.0, 22, 1.0f))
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
                categoryLabel = "Materiales",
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
        assertTrue(allLines.any { it.contains("Periodo: Nov 2026") && it.contains("Categoría: Materiales") })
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
    fun `UT-24 SettingsScreen exposes Favorites first, All section, export format, and preference reset`() {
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

        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_favorites_section"))
        composeRule.onNodeWithTag("settings_favorites_section").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_fav_currency_UYU").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_all_section"))
        composeRule.onNodeWithTag("settings_all_section").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_format_PDF"))
        composeRule.onNodeWithTag("settings_format_PDF").performClick()
        assertEquals(ExportFormat.PDF, selectedFormat)

        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_fav_currency_UYU"))
        composeRule.onNodeWithTag("settings_fav_currency_UYU").performClick()
        assertEquals("UYU", selectedCurrency)

        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_reset_button"))
        composeRule.onNodeWithTag("settings_reset_button").performClick()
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
                        CategoryBreakdown(ExpenseCategory.MATERIALS, "USD", 150.0, 1, 0.75f),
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
            merchantName = "Ferretería",
            totalAmount = 150.0,
            taxAmount = 15.0,
            subtotalAmount = 135.0,
            currency = "USD",
            category = ExpenseCategory.MATERIALS.name,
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
            .performScrollToNode(hasTestTag("donut_legend_row_MATERIALS"))
        composeRule.onNodeWithTag("donut_legend_row_MATERIALS").assertIsDisplayed()
        composeRule.onNodeWithTag("donut_legend_row_FUEL").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("75%").assertExists()
        composeRule.onNodeWithText("25%").assertExists()

        // Tap legend row toggles category filter
        composeRule.onNodeWithTag("donut_legend_row_MATERIALS").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(ExpenseCategory.MATERIALS), toggledCategories)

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
}
