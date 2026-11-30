package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.core.LocalTestSessionStore
import com.example.data.model.CategoryBreakdown
import com.example.data.model.CurrencySummary
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseSource
import com.example.data.model.ExpenseSummary
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.ExportFormat
import com.example.data.model.SyncStatus
import com.example.data.preferences.InMemoryUserPreferencesStore
import com.example.data.repository.ReceiptAiRepository
import com.example.testutil.FakeExpenseStore
import com.example.testutil.clearFileProviderCache
import com.example.ui.AppNavigation
import com.example.ui.components.ExpenseDetailContent
import com.example.ui.components.MonthlySpendingLimitCard
import com.example.ui.theme.TicketFlowTheme
import com.example.ui.viewmodel.DashboardViewData
import com.example.ui.viewmodel.DeductibleFilter
import com.example.ui.viewmodel.ExpenseFilters
import com.example.ui.viewmodel.ExpenseSortOrder
import com.example.ui.viewmodel.ExpensesUiState
import com.example.ui.viewmodel.ExpensesViewModel
import com.example.ui.viewmodel.MonthlySpendingLimitStatus
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AllFeaturesCujRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        clearFileProviderCache()
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:000000000000:android:0000000000000000")
                    .setApiKey("test-only-placeholder-key")
                    .setProjectId("test-project")
                    .build()
            )
        }
        LocalTestSessionStore.setLocalTestActive(context, false)
    }

    @After
    fun tearDown() {
        LocalTestSessionStore.setLocalTestActive(context, false)
        clearFileProviderCache()
    }

    private fun sampleExpense(
        id: String,
        merchant: String,
        total: Double = 1000.0,
        tax: Double = 180.0,
        currency: String = "UYU",
        category: ExpenseCategory = ExpenseCategory.SERVICES,
        receiptDate: String = "2026-11-28",
        deductible: Boolean = true,
        source: ExpenseSource = ExpenseSource.MANUAL,
        syncStatus: SyncStatus = SyncStatus.SYNCED,
        projectTag: String? = null,
        notes: String? = null,
        lineItems: List<String> = emptyList()
    ) = Expense(
        id = id,
        userId = "user_a",
        merchantName = merchant,
        totalAmount = total,
        taxAmount = tax,
        subtotalAmount = total - tax,
        currency = currency,
        category = category.name,
        receiptDate = receiptDate,
        monthKey = receiptDate.take(7),
        projectTag = projectTag,
        deductible = deductible,
        notes = notes,
        lineItemsSummary = lineItems,
        source = source.name,
        syncStatus = syncStatus.name
    )

    @Test
    fun `UT-48 ExpensesScreen CUJ with ViewModel filters by store name, date formats, chips, empty state, and wide detail pane`() {
        val store = FakeExpenseStore()
        val expDisco = sampleExpense(
            id = "e_disco",
            merchant = "Supermercado Disco",
            total = 1450.0,
            currency = "UYU",
            category = ExpenseCategory.MEALS,
            receiptDate = "2026-11-28",
            deductible = false,
            source = ExpenseSource.MANUAL
        )
        val expAntel = sampleExpense(
            id = "e_antel",
            merchant = "Antel Fibra",
            total = 1890.0,
            currency = "USD",
            category = ExpenseCategory.SERVICES,
            receiptDate = "2026-11-15",
            deductible = true,
            source = ExpenseSource.AI_SCAN
        )
        store.setExpenses(listOf(expDisco, expAntel))

        val fixedNow = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse("2026-11-28")!!
        val viewModel = ExpensesViewModel(
            repository = store,
            aiRepository = ReceiptAiRepository(),
            currentUserId = "user_a",
            preferencesStore = InMemoryUserPreferencesStore(),
            currentDateProvider = { fixedNow }
        )

        composeRule.setContent {
            val viewData by viewModel.viewData.collectAsStateWithLifecycle()
            val selectedExpense by viewModel.selectedExpense.collectAsStateWithLifecycle()
            TicketFlowTheme {
                Box(modifier = Modifier.width(800.dp)) {
                    ExpensesScreen(
                        data = viewData,
                        selectedExpense = selectedExpense,
                        isWideLayout = true,
                        onSearchChange = viewModel::setSearchQuery,
                        onSelectMonth = viewModel::setMonthFilter,
                        onToggleCategory = viewModel::toggleCategoryFilter,
                        onClearCategories = { viewModel.setCategoryFilters(emptySet()) },
                        onToggleDeductible = viewModel::toggleOnlyDeductible,
                        onSelectDeductibleFilter = viewModel::setDeductibleFilter,
                        onSelectCurrency = viewModel::setCurrencyFilter,
                        onSelectSource = viewModel::setSourceFilter,
                        onSelectSortOrder = viewModel::setSortOrder,
                        onClearFilters = viewModel::clearAllFilters,
                        onExpenseClick = viewModel::selectExpense,
                        onEditExpense = {},
                        onDeleteExpense = {},
                        onScanClick = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Wide layout starts with detail placeholder and both cards visible
        composeRule.onNodeWithText("Selecciona un gasto").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_card_e_disco").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_card_e_antel").assertIsDisplayed()

        // Search by store name filters to Supermercado Disco
        composeRule.onNodeWithTag("expenses_search_input").performTextInput("Disco")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expense_card_e_disco").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_card_e_antel").assertDoesNotExist()

        // Click card in wide layout -> populates right-hand detail pane
        composeRule.onNodeWithTag("expense_card_e_disco").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("detail_edit_button").assertIsDisplayed()

        // Search by slash date filters accurately to Antel (15/11/2026)
        composeRule.onNodeWithTag("expenses_search_clear_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expenses_search_input").performTextInput("15/11/2026")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expense_card_e_antel").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_card_e_disco").assertDoesNotExist()

        // Non-matching search shows friendly filtered empty state and Limpiar filtros restores list
        composeRule.onNodeWithTag("expenses_search_clear_button").performClick()
        composeRule.onNodeWithTag("expenses_search_input").performTextInput("Inexistente")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sin resultados con estos filtros").assertIsDisplayed()
        composeRule.onNodeWithTag("empty_state_scan_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            viewModel.viewData.value.filteredExpenses.size == 2
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expense_card_e_disco").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_card_e_antel").assertIsDisplayed()

        // Cycle 3-way deductible chip + currency chip + source chip + sort chip
        composeRule.onNodeWithTag("filter_deductible_chip").performClick() // DEDUCTIBLE_ONLY
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expense_card_e_antel").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_card_e_disco").assertDoesNotExist()

        composeRule.onNodeWithTag("filter_deductible_chip").performClick() // NON_DEDUCTIBLE_ONLY
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expense_card_e_disco").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_card_e_antel").assertDoesNotExist()

        composeRule.onNodeWithTag("filter_deductible_chip").performClick() // ALL
        composeRule.onNodeWithTag("filter_currency_USD").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expense_card_e_antel").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_card_e_disco").assertDoesNotExist()

        composeRule.onNodeWithTag("filter_currency_USD").performClick() // Clear currency filter
        composeRule.onNodeWithTag("filter_source_AI_SCAN").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expense_card_e_antel").assertIsDisplayed()

        composeRule.onNodeWithTag("filter_sort_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(ExpenseSortOrder.DATE_ASC, viewModel.filters.value.sortOrder)
    }

    @Test
    fun `UT-49 ExpenseDetailContent displays complete receipt metadata and triggers edit and delete confirmation`() {
        var edited = false
        var deleted = false
        val expense = sampleExpense(
            id = "e_detail",
            merchant = "UTE Energía",
            total = 3200.0,
            tax = 576.0,
            currency = "UYU",
            category = ExpenseCategory.SERVICES,
            receiptDate = "2026-11-20",
            deductible = true,
            source = ExpenseSource.AI_SCAN,
            syncStatus = SyncStatus.PENDING_CREATE,
            projectTag = "Local Comercial",
            notes = "Medidor principal",
            lineItems = listOf("Cargo fijo • UYU 400.00", "Energía activa • UYU 2800.00")
        )

        composeRule.setContent {
            TicketFlowTheme {
                ExpenseDetailContent(
                    expense = expense,
                    onEdit = { edited = true },
                    onDelete = { deleted = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("UTE Energía").assertIsDisplayed()
        composeRule.onNodeWithText("Local Comercial").assertIsDisplayed()
        composeRule.onNodeWithText("Escaneado con IA").assertIsDisplayed()
        composeRule.onNodeWithText("Pendiente de subir (Room)").assertIsDisplayed()
        composeRule.onNodeWithText("Cargo fijo • UYU 400.00").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Medidor principal").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("detail_edit_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(edited)

        composeRule.onNodeWithTag("detail_delete_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Eliminar gasto").assertIsDisplayed()
        // Confirm button inside AlertDialog
        composeRule.onNode(hasText("Eliminar") and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForIdle()
        assertTrue(deleted)
    }

    @Test
    fun `UT-50 DashboardScreen and MonthlySpendingLimitCard cover loading, error, active filters, warning presets, and validation`() {
        val statusState = androidx.compose.runtime.mutableStateOf(
            MonthlySpendingLimitStatus(
                monthKey = "2026-11",
                currency = "UYU",
                spentAmount = 21_000.0,
                limitAmount = 25_000.0,
                otherCurrencyTotals = mapOf("USD" to 150.0)
            )
        )
        var updatedLimit: Double? = null

        composeRule.setContent {
            TicketFlowTheme {
                MonthlySpendingLimitCard(
                    status = statusState.value,
                    onUpdateLimit = { updatedLimit = it }
                )
            }
        }

        // Warning state (84% used) + otherCurrencyTotals notice
        composeRule.waitForIdle()
        composeRule.onNodeWithText("84%").assertIsDisplayed()
        composeRule.onNodeWithText("Cerca del límite").assertIsDisplayed()
        composeRule.onNodeWithTag("spending_limit_other_currencies").assertIsDisplayed()

        // Loading & Error states on MonthlySpendingLimitCard
        statusState.value = statusState.value.copy(isLoading = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("monthly_spending_limit_loading").assertIsDisplayed()

        statusState.value = statusState.value.copy(isLoading = false, errorMessage = "Sin conexión a Firestore")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("monthly_spending_limit_error").assertIsDisplayed()
        composeRule.onNodeWithText("Sin conexión a Firestore").assertIsDisplayed()

        // Edit dialog validation rejects <= 0 and applies quick preset chip
        statusState.value = statusState.value.copy(errorMessage = null)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_monthly_limit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("monthly_limit_input").performTextClearance()
        composeRule.onNodeWithTag("monthly_limit_input").performTextInput("0")
        composeRule.onNodeWithTag("save_monthly_limit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ingresa un importe válido mayor a 0.").assertIsDisplayed()

        composeRule.onNodeWithTag("monthly_limit_preset_50000").performClick()
        composeRule.onNodeWithTag("save_monthly_limit_button").performClick()
        composeRule.waitForIdle()
        assertEquals(50_000.0, updatedLimit ?: 0.0, 0.001)
    }

    @Test
    fun `UT-51 DashboardScreen renders Error, Empty, MixedCurrencies Hero, and ViewAll callback`() {
        var viewAllClicked = false
        var clearedFilters = false
        val uiState = androidx.compose.runtime.mutableStateOf<DashboardViewData>(
            DashboardViewData(
                uiState = ExpensesUiState.Error("Error al cargar datos"),
                filteredExpenses = emptyList(),
                availableMonths = emptyList(),
                summary = ExpenseSummary(),
                filters = ExpenseFilters()
            )
        )

        composeRule.setContent {
            TicketFlowTheme {
                DashboardScreen(
                    data = uiState.value,
                    onSelectMonth = {},
                    onToggleCategory = {},
                    onClearFilters = { clearedFilters = true },
                    onExpenseClick = {},
                    onScanClick = {},
                    onViewAllExpenses = { viewAllClicked = true }
                )
            }
        }

        // Error state
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Error al cargar datos").assertIsDisplayed()

        // Empty success state
        uiState.value = DashboardViewData(
            uiState = ExpensesUiState.Success(emptyList()),
            filteredExpenses = emptyList(),
            availableMonths = emptyList(),
            summary = ExpenseSummary(),
            filters = ExpenseFilters(),
            currentMonthKey = "2026-11"
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_list")
            .performScrollToNode(hasTestTag("empty_state_scan_button"))
        composeRule.onNodeWithTag("empty_state_scan_button").assertIsDisplayed()

        // Populated mixed-currency state (> 5 expenses shows "Ver todos") + active filters banner
        val manyExpenses = (1..6).map { idx ->
            sampleExpense(
                id = "m_$idx",
                merchant = "Comercio $idx",
                total = 100.0 * idx,
                currency = if (idx % 2 == 0) "USD" else "UYU",
                category = ExpenseCategory.SERVICES
            )
        }
        val mixedSummary = ExpenseSummary(
            receiptCount = 6,
            currencySummaries = listOf(
                CurrencySummary(
                    currency = "UYU",
                    totalSpent = 900.0,
                    totalTax = 100.0,
                    deductibleTotal = 900.0,
                    nonDeductibleTotal = 0.0,
                    deductibleRatio = 1.0f,
                    receiptCount = 3,
                    categories = listOf(CategoryBreakdown(ExpenseCategory.SERVICES, "UYU", 900.0, 3, 1.0f))
                ),
                CurrencySummary(
                    currency = "USD",
                    totalSpent = 1200.0,
                    totalTax = 200.0,
                    deductibleTotal = 600.0,
                    nonDeductibleTotal = 600.0,
                    deductibleRatio = 0.5f,
                    receiptCount = 3,
                    categories = listOf(CategoryBreakdown(ExpenseCategory.SERVICES, "USD", 1200.0, 3, 1.0f))
                )
            )
        )
        uiState.value = DashboardViewData(
            uiState = ExpensesUiState.Success(manyExpenses),
            filteredExpenses = manyExpenses,
            availableMonths = listOf("2026-11"),
            availableCurrencies = listOf("UYU", "USD"),
            summary = mixedSummary,
            filters = ExpenseFilters(selectedCurrency = "USD"),
            currentMonthKey = "2026-11",
            currentMonthSummary = mixedSummary
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_list")
            .performScrollToNode(hasText("Filtros activos (1)"))
        composeRule.onNodeWithText("Filtros activos (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Limpiar").performClick()
        composeRule.waitForIdle()
        assertTrue(clearedFilters)

        composeRule.onNodeWithTag("dashboard_list")
            .performScrollToNode(hasTestTag("hero_currency_group_UYU"))
        composeRule.onNodeWithTag("hero_currency_group_UYU").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_list")
            .performScrollToNode(hasTestTag("hero_currency_group_USD"))
        composeRule.onNodeWithTag("hero_currency_group_USD").assertIsDisplayed()

        composeRule.onNodeWithTag("dashboard_list")
            .performScrollToNode(hasTestTag("expense_card_m_1"))
        composeRule.onNodeWithText("Ver todos").performClick()
        composeRule.waitForIdle()
        assertTrue(viewAllClicked)
    }

    @Test
    fun `UT-52 ReportsScreen empty state disables actions and ReportPreviewDialog previews PDF, shares, and closes`() {
        val sample = sampleExpense(
            id = "rep_pdf",
            merchant = "Antel",
            total = 1500.0,
            currency = "UYU",
            category = ExpenseCategory.SERVICES
        )
        val hasDataState = androidx.compose.runtime.mutableStateOf(false)
        var sharedPdf = false

        composeRule.setContent {
            val emptyData = DashboardViewData(
                uiState = ExpensesUiState.Success(emptyList()),
                filteredExpenses = emptyList(),
                availableMonths = emptyList(),
                summary = ExpenseSummary(),
                filters = ExpenseFilters()
            )
            val fullData = DashboardViewData(
                uiState = ExpensesUiState.Success(listOf(sample)),
                filteredExpenses = listOf(sample),
                availableMonths = listOf("2026-11"),
                availableCurrencies = listOf("UYU"),
                summary = ExpenseSummary(
                    receiptCount = 1,
                    currencySummaries = listOf(
                        CurrencySummary(
                            currency = "UYU",
                            totalSpent = 1500.0,
                            totalTax = 270.0,
                            deductibleTotal = 1500.0,
                            nonDeductibleTotal = 0.0,
                            deductibleRatio = 1.0f,
                            receiptCount = 1,
                            categories = listOf(CategoryBreakdown(ExpenseCategory.SERVICES, "UYU", 1500.0, 1, 1.0f))
                        )
                    )
                ),
                filters = ExpenseFilters(
                    selectedMonthKey = "2026-11",
                    selectedCategories = setOf(ExpenseCategory.SERVICES),
                    deductibleFilter = DeductibleFilter.DEDUCTIBLE_ONLY
                )
            )
            TicketFlowTheme {
                ReportsScreen(
                    data = if (hasDataState.value) fullData else emptyData,
                    preferredExportFormat = ExportFormat.PDF,
                    onExport = { if (it == ExportFormat.PDF) sharedPdf = true },
                    onScanClick = {}
                )
            }
        }

        // Empty state disables export/preview/local-save actions
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_report_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("save_local_report_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("export_report_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("reports_list")
            .performScrollToNode(hasText("Sin datos para reportar"))
        composeRule.onNodeWithText("Sin datos para reportar").assertIsDisplayed()

        // Switch to populated PDF report -> scroll back up -> open preview -> trigger share -> close preview
        hasDataState.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reports_list")
            .performScrollToNode(hasTestTag("preview_report_button"))
        composeRule.onNodeWithTag("preview_report_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("report_preview_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Vista previa (PDF)").assertIsDisplayed()
        composeRule.onNodeWithText("Páginas PDF").assertIsDisplayed()
        composeRule.onNodeWithTag("preview_share_button").performClick()
        composeRule.waitForIdle()
        assertTrue(sharedPdf)

        composeRule.onNodeWithTag("close_report_preview_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("report_preview_dialog").assertDoesNotExist()
    }

    @Test
    fun `UT-53 AppNavigation end-to-end local test login, tab navigation, settings back navigation, and sign out`() {
        composeRule.setContent {
            TicketFlowTheme {
                AppNavigation()
            }
        }

        // Start unauthenticated on AuthScreen -> enter Local Test mode
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("local_test_login_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Dashboard with local_mode_badge and scan FAB
        composeRule.onNodeWithTag("local_mode_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("fab_scan_receipt").assertIsDisplayed()

        // Navigate across tabs (Expenses -> Reports -> Dashboard)
        composeRule.onNodeWithTag("nav_tab_EXPENSES").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expenses_search_input").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_REPORTS").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("report_title_input").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_DASHBOARD").performClick()
        composeRule.waitForIdle()

        // Open Settings screen and return via back button
        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_list").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("local_mode_badge").assertIsDisplayed()

        // Sign out via confirmation dialog -> returns to AuthScreen
        composeRule.onNodeWithTag("sign_out_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Confirmar").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("local_test_login_button").assertExists()
    }
}
