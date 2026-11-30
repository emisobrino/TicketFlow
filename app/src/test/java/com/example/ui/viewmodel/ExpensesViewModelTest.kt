package com.example.ui.viewmodel

import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.example.data.model.ExportFormat
import com.example.data.model.SyncStatus
import com.example.data.preferences.InMemoryUserPreferencesStore
import com.example.data.preferences.UserPreferences
import com.example.data.repository.ReceiptAiRepository
import com.example.testutil.FakeExpenseStore
import com.example.testutil.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExpensesViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun sampleExpense(
        id: String,
        userId: String = "user_a",
        merchant: String = "Ferreteria",
        total: Double = 100.0,
        tax: Double = 16.0,
        currency: String = "USD",
        category: ExpenseCategory = ExpenseCategory.SERVICES,
        monthKey: String = "2026-11",
        deductible: Boolean = true,
        syncStatus: SyncStatus = SyncStatus.SYNCED
    ) = Expense(
        id = id,
        userId = userId,
        merchantName = merchant,
        totalAmount = total,
        taxAmount = tax,
        subtotalAmount = total - tax,
        currency = currency,
        category = category.name,
        receiptDate = "$monthKey-15",
        monthKey = monthKey,
        deductible = deductible,
        source = ExpenseSource.MANUAL.name,
        syncStatus = syncStatus.name
    )

    private fun sampleDraft(merchant: String = "Proveedor", total: Double = 12.50) = ExpenseDraftInput(
        merchantName = merchant,
        totalAmount = total,
        taxAmount = 2.0,
        subtotalAmount = total - 2.0,
        currency = "USD",
        category = ExpenseCategory.TOOLS,
        receiptDate = "2026-11-28",
        projectTag = "Proyecto A",
        deductible = true,
        notes = "",
        lineItemsSummary = listOf("Broca • USD 10.50"),
        source = ExpenseSource.MANUAL
    )

    @Test
    fun `UT-07 saveExpense updates scanState to Idle on success and recovers to Reviewing on failure`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            val viewModel = ExpensesViewModel(store, ReceiptAiRepository(), "user_a")
            val collector = backgroundScope.launch { viewModel.viewData.collect {} }
            val events = mutableListOf<String>()
            val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.events.collect { events.add(it) }
            }
            advanceUntilIdle()

            store.nextAddResult = Result.failure(IllegalStateException("Error simulado"))
            viewModel.saveExpense(sampleDraft(), editingExpenseId = null, previewUri = null)
            advanceUntilIdle()
            assertTrue(viewModel.scanState.value is ScanUiState.Reviewing)
            assertEquals(listOf("Error simulado"), events)

            store.nextAddResult = null
            viewModel.saveExpense(sampleDraft(merchant = "Casa Central", total = 12.50), editingExpenseId = null, previewUri = null)
            advanceUntilIdle()
            assertEquals(ScanUiState.Idle, viewModel.scanState.value)
            assertEquals(listOf("Error simulado", "Gasto guardado"), events)

            val successState = viewModel.viewData.value.uiState as ExpensesUiState.Success
            assertEquals(1, successState.expenses.size)
            assertEquals("Casa Central", successState.expenses.first().merchantName)

            collector.cancel()
            eventJob.cancel()
        }

    @Test
    fun `UT-07 deleteExpense clears selectedExpense when deleted item matches`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            val exp = sampleExpense("exp_1")
            store.setExpenses(listOf(exp))
            val viewModel = ExpensesViewModel(store, ReceiptAiRepository(), "user_a")
            val collector = backgroundScope.launch { viewModel.viewData.collect {} }
            advanceUntilIdle()

            viewModel.selectExpense(exp)
            assertEquals(exp, viewModel.selectedExpense.value)

            viewModel.deleteExpense("exp_1")
            advanceUntilIdle()
            assertNull(viewModel.selectedExpense.value)
            assertTrue((viewModel.viewData.value.uiState as ExpensesUiState.Success).expenses.isEmpty())

            collector.cancel()
        }

    @Test
    fun `UT-08 syncPendingNow guards against concurrent re-entry and filters compute accurate summary`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            store.setExpenses(
                listOf(
                    sampleExpense("e1", total = 100.0, tax = 16.0, category = ExpenseCategory.SERVICES, monthKey = "2026-11", deductible = true),
                    sampleExpense("e2", total = 50.0, tax = 0.0, category = ExpenseCategory.MEALS, monthKey = "2026-11", deductible = false),
                    sampleExpense("e3", total = 200.0, tax = 32.0, category = ExpenseCategory.FUEL, monthKey = "2026-10", deductible = true)
                )
            )
            val gate = CompletableDeferred<Unit>()
            store.onSyncStarted = { gate.await() }
            store.nextSyncResult = Result.success(1)

            val viewModel = ExpensesViewModel(store, ReceiptAiRepository(), "user_a")
            val collector = backgroundScope.launch { viewModel.viewData.collect {} }
            advanceUntilIdle()

            viewModel.setMonthFilter("2026-11")
            viewModel.toggleOnlyDeductible()
            advanceUntilIdle()

            val summary = viewModel.viewData.value.summary
            assertEquals(1, summary.receiptCount)
            assertEquals(100.0, summary.totalSpent, 0.001)
            assertEquals(16.0, summary.totalTax, 0.001)
            assertEquals(100.0, summary.deductibleTotal, 0.001)

            viewModel.syncPendingNow(silent = true)
            runCurrent()
            viewModel.syncPendingNow(silent = true)
            runCurrent()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, store.syncCallCount)
            collector.cancel()
        }

    @Test
    fun `UT-09 session isolation ensures ViewModel only surfaces expenses for its currentUserId`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            store.setExpenses(
                listOf(
                    sampleExpense("a1", userId = "user_a", merchant = "Tienda A", syncStatus = SyncStatus.PENDING_CREATE),
                    sampleExpense("b1", userId = "user_b", merchant = "Tienda B", syncStatus = SyncStatus.PENDING_CREATE)
                )
            )

            val vmA = ExpensesViewModel(store, ReceiptAiRepository(), "user_a")
            val collectorA = backgroundScope.launch { vmA.viewData.collect {} }
            val pendingA = backgroundScope.launch { vmA.pendingSyncCount.collect {} }
            advanceUntilIdle()

            val dataA = vmA.viewData.first { it.uiState is ExpensesUiState.Success }
            assertEquals(listOf("Tienda A"), dataA.filteredExpenses.map { it.merchantName })
            assertEquals(1, vmA.pendingSyncCount.value)

            collectorA.cancel()
            pendingA.cancel()
        }

    @Test
    fun `UT-16 mixed currencies group totals, tax, deductibles, categories and ratios without conversion and respect filters`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            store.setExpenses(
                listOf(
                    sampleExpense(
                        id = "usd_1",
                        merchant = "Amazon",
                        total = 100.0,
                        tax = 10.0,
                        currency = "USD",
                        category = ExpenseCategory.TOOLS,
                        monthKey = "2026-11",
                        deductible = true
                    ),
                    sampleExpense(
                        id = "uyu_1",
                        merchant = "Tienda Montevideo",
                        total = 100.0,
                        tax = 22.0,
                        currency = "UYU",
                        category = ExpenseCategory.MEALS,
                        monthKey = "2026-11",
                        deductible = false
                    ),
                    sampleExpense(
                        id = "uyu_2",
                        merchant = "Ferreteria Sur",
                        total = 300.0,
                        tax = 66.0,
                        currency = "UYU",
                        category = ExpenseCategory.SERVICES,
                        monthKey = "2026-10",
                        deductible = true
                    )
                )
            )

            val viewModel = ExpensesViewModel(store, ReceiptAiRepository(), "user_a")
            val collector = backgroundScope.launch { viewModel.viewData.collect {} }
            advanceUntilIdle()

            val fullSummary = viewModel.viewData.value.summary
            assertEquals(3, fullSummary.receiptCount)
            assertTrue(fullSummary.hasMixedCurrencies)
            assertEquals(2, fullSummary.currencySummaries.size)

            val uyu = fullSummary.currencySummaries.first { it.currency == "UYU" }
            assertEquals(400.0, uyu.totalSpent, 0.001)
            assertEquals(88.0, uyu.totalTax, 0.001)
            assertEquals(300.0, uyu.deductibleTotal, 0.001)
            assertEquals(100.0, uyu.nonDeductibleTotal, 0.001)
            assertEquals(0.75f, uyu.deductibleRatio, 0.001f)
            assertEquals(2, uyu.categories.size)
            assertEquals(0.75f, uyu.categories.first { it.category == ExpenseCategory.SERVICES }.fraction, 0.001f)
            assertEquals(0.25f, uyu.categories.first { it.category == ExpenseCategory.MEALS }.fraction, 0.001f)

            val usd = fullSummary.currencySummaries.first { it.currency == "USD" }
            assertEquals(100.0, usd.totalSpent, 0.001)
            assertEquals(10.0, usd.totalTax, 0.001)
            assertEquals(100.0, usd.deductibleTotal, 0.001)
            assertEquals(1.0f, usd.deductibleRatio, 0.001f)
            assertEquals(1.0f, usd.categories.single().fraction, 0.001f)

            // Apply month filter -> only November receipts (100 USD and 100 UYU)
            viewModel.setMonthFilter("2026-11")
            advanceUntilIdle()
            val novSummary = viewModel.viewData.value.summary
            assertEquals(2, novSummary.receiptCount)
            assertEquals(100.0, novSummary.currencySummaries.first { it.currency == "USD" }.totalSpent, 0.001)
            assertEquals(100.0, novSummary.currencySummaries.first { it.currency == "UYU" }.totalSpent, 0.001)

            // Apply deductible filter -> only 100 USD remains
            viewModel.toggleOnlyDeductible()
            advanceUntilIdle()
            val dedSummary = viewModel.viewData.value.summary
            assertEquals(1, dedSummary.receiptCount)
            assertEquals(listOf("USD"), dedSummary.currencySummaries.map { it.currency })

            collector.cancel()
        }

    @Test
    fun `UT-17 default currency preference applies only to new manual drafts, preserves historical edit currency, and reset keeps expenses`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            val historicalExpense = sampleExpense(
                id = "hist_cad",
                merchant = "Toronto Hardware",
                total = 85.0,
                tax = 11.0,
                currency = "CAD"
            )
            store.setExpenses(listOf(historicalExpense))

            val prefsStore = InMemoryUserPreferencesStore(
                mapOf(
                    "uid_user_a" to UserPreferences(
                        defaultCurrency = "MXN",
                        favoriteCurrencies = setOf("UYU", "MXN"),
                        preferredExportFormat = ExportFormat.PDF
                    )
                )
            )

            val viewModel = ExpensesViewModel(
                repository = store,
                aiRepository = ReceiptAiRepository(),
                currentUserId = "user_a",
                preferencesStore = prefsStore,
                preferenceScopeKey = "uid_user_a"
            )
            val dataCollector = backgroundScope.launch { viewModel.viewData.collect {} }
            val prefsCollector = backgroundScope.launch { viewModel.userPreferences.collect {} }
            advanceUntilIdle()

            // New manual draft applies defaultCurrency = MXN
            viewModel.startManualDraft()
            val manualReview = viewModel.scanState.value as ScanUiState.Reviewing
            assertEquals("MXN", manualReview.draft.currency)

            // Editing historical expense preserves outside-catalog currency = CAD
            viewModel.startEditing(historicalExpense)
            val editReview = viewModel.scanState.value as ScanUiState.Reviewing
            assertEquals("CAD", editReview.draft.currency)

            // Reset preferences restores default UYU without deleting expenses
            viewModel.resetPreferences()
            advanceUntilIdle()
            assertEquals("UYU", viewModel.userPreferences.value.defaultCurrency)
            assertTrue(viewModel.userPreferences.value.favoriteCurrencies.isEmpty())
            assertEquals(ExportFormat.CSV, viewModel.userPreferences.value.preferredExportFormat)
            assertEquals(1, viewModel.viewData.value.filteredExpenses.size)
            assertEquals("CAD", viewModel.viewData.value.filteredExpenses.first().currency)

            dataCollector.cancel()
            prefsCollector.cancel()
        }

    @Test
    fun `UT-25 currentMonthSummary isolates current month category distribution across filters and currencies`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            store.setExpenses(
                listOf(
                    sampleExpense(
                        id = "nov_mat",
                        total = 150.0,
                        currency = "USD",
                        category = ExpenseCategory.SERVICES,
                        monthKey = "2026-11"
                    ),
                    sampleExpense(
                        id = "nov_fuel",
                        total = 50.0,
                        currency = "USD",
                        category = ExpenseCategory.FUEL,
                        monthKey = "2026-11"
                    ),
                    sampleExpense(
                        id = "nov_uyu",
                        total = 400.0,
                        currency = "UYU",
                        category = ExpenseCategory.MEALS,
                        monthKey = "2026-11"
                    ),
                    sampleExpense(
                        id = "oct_old",
                        total = 999.0,
                        currency = "USD",
                        category = ExpenseCategory.TOOLS,
                        monthKey = "2026-10"
                    )
                )
            )
            val fixedNow = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse("2026-11-28")!!
            val viewModel = ExpensesViewModel(
                repository = store,
                aiRepository = ReceiptAiRepository(),
                currentUserId = "user_a",
                currentDateProvider = { fixedNow }
            )
            val collector = backgroundScope.launch { viewModel.viewData.collect {} }
            advanceUntilIdle()

            // Switch main dashboard filter to October + TOOLS; currentMonthSummary must still reflect all Nov 2026 categories
            viewModel.setMonthFilter("2026-10")
            viewModel.toggleCategoryFilter(ExpenseCategory.TOOLS)
            advanceUntilIdle()

            val data = viewModel.viewData.value
            assertEquals("2026-11", data.currentMonthKey)
            assertEquals(3, data.currentMonthSummary.receiptCount)

            val usd = data.currentMonthSummary.currencySummaries.first { it.currency == "USD" }
            assertEquals(200.0, usd.totalSpent, 0.001)
            assertEquals(2, usd.categories.size)
            assertEquals(ExpenseCategory.SERVICES, usd.categories[0].category)
            assertEquals(0.75f, usd.categories[0].fraction, 0.001f)
            assertEquals(ExpenseCategory.FUEL, usd.categories[1].category)
            assertEquals(0.25f, usd.categories[1].fraction, 0.001f)

            val uyu = data.currentMonthSummary.currencySummaries.first { it.currency == "UYU" }
            assertEquals(400.0, uyu.totalSpent, 0.001)
            assertEquals(ExpenseCategory.MEALS, uyu.categories.single().category)
            assertEquals(1.0f, uyu.categories.single().fraction, 0.001f)

            collector.cancel()
        }

    @Test
    fun `UT-33 expanded filters support multi-category, 3-way deductibility, currency, source, UTE Antel search, and sorting`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            store.setExpenses(
                listOf(
                    sampleExpense(
                        id = "rent_1",
                        merchant = "Inmobiliaria Centro",
                        total = 25000.0,
                        currency = "UYU",
                        category = ExpenseCategory.RENT,
                        deductible = false
                    ).copy(source = ExpenseSource.MANUAL.name),
                    sampleExpense(
                        id = "ute_1",
                        merchant = "Factura Mensual Energia",
                        total = 3200.0,
                        currency = "UYU",
                        category = ExpenseCategory.SERVICES,
                        deductible = true
                    ).copy(source = ExpenseSource.AI_SCAN.name),
                    sampleExpense(
                        id = "tech_1",
                        merchant = "Notebook Pro",
                        total = 1200.0,
                        currency = "USD",
                        category = ExpenseCategory.TECHNOLOGY,
                        deductible = true
                    ).copy(source = ExpenseSource.AI_SCAN.name),
                    sampleExpense(
                        id = "card_1",
                        merchant = "Resumen Visa",
                        total = 450.0,
                        currency = "USD",
                        category = ExpenseCategory.CARD_PAYMENT,
                        deductible = false
                    ).copy(source = ExpenseSource.MANUAL.name)
                )
            )
            val viewModel = ExpensesViewModel(store, ReceiptAiRepository(), "user_a")
            val collector = backgroundScope.launch { viewModel.viewData.collect {} }
            advanceUntilIdle()

            // Available currencies collected dynamically
            assertEquals(listOf("USD", "UYU"), viewModel.viewData.value.availableCurrencies)

            // Multi-category toggle selects RENT and CARD_PAYMENT simultaneously
            viewModel.toggleCategoryFilter(ExpenseCategory.RENT)
            viewModel.toggleCategoryFilter(ExpenseCategory.CARD_PAYMENT)
            advanceUntilIdle()
            assertEquals(setOf("rent_1", "card_1"), viewModel.viewData.value.filteredExpenses.map { it.id }.toSet())

            // Sort by amount ascending -> 450.0 before 25000.0
            viewModel.setSortOrder(ExpenseSortOrder.AMOUNT_ASC)
            advanceUntilIdle()
            assertEquals(listOf("card_1", "rent_1"), viewModel.viewData.value.filteredExpenses.map { it.id })

            // Currency filter narrows to USD -> only card_1 remains
            viewModel.setCurrencyFilter("USD")
            advanceUntilIdle()
            assertEquals(listOf("card_1"), viewModel.viewData.value.filteredExpenses.map { it.id })

            // Reset, then test NON_DEDUCTIBLE_ONLY + MANUAL source
            viewModel.clearAllFilters()
            viewModel.setDeductibleFilter(DeductibleFilter.NON_DEDUCTIBLE_ONLY)
            viewModel.setSourceFilter(ExpenseSource.MANUAL)
            viewModel.setSortOrder(ExpenseSortOrder.AMOUNT_DESC)
            advanceUntilIdle()
            assertEquals(listOf("rent_1", "card_1"), viewModel.viewData.value.filteredExpenses.map { it.id })

            // Search for "UTE" matches SERVICES via examplesEs
            viewModel.clearAllFilters()
            viewModel.setSearchQuery("UTE")
            advanceUntilIdle()
            assertEquals(listOf("ute_1"), viewModel.viewData.value.filteredExpenses.map { it.id })

            // Snapshot reflects custom title and active filters
            val snapshot = viewModel.currentExportFilterSnapshot("Gastos UTE y Antel")
            assertEquals("Gastos UTE y Antel", snapshot.reportTitle)
            assertEquals("UTE", snapshot.searchQuery)
            assertEquals("ticketflow_gastos_completo.pdf", viewModel.suggestedReportFileName(ExportFormat.PDF))

            collector.cancel()
        }

    @Test
    fun `UT-38 spendingLimitStatus computes current month Firestore totals, threshold states, and limit updates`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            store.setExpenses(
                listOf(
                    sampleExpense(
                        id = "nov_uyu_1",
                        total = 15_000.0,
                        currency = "UYU",
                        category = ExpenseCategory.RENT,
                        monthKey = "2026-11"
                    ),
                    sampleExpense(
                        id = "nov_uyu_2",
                        total = 6_000.0,
                        currency = "UYU",
                        category = ExpenseCategory.SERVICES,
                        monthKey = "2026-11"
                    ),
                    sampleExpense(
                        id = "nov_usd_1",
                        total = 120.0,
                        currency = "USD",
                        category = ExpenseCategory.TECHNOLOGY,
                        monthKey = "2026-11"
                    ),
                    sampleExpense(
                        id = "oct_uyu_old",
                        total = 50_000.0,
                        currency = "UYU",
                        category = ExpenseCategory.TOOLS,
                        monthKey = "2026-10"
                    )
                )
            )
            val fixedNow = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse("2026-11-28")!!
            val prefsStore = InMemoryUserPreferencesStore()
            val viewModel = ExpensesViewModel(
                repository = store,
                aiRepository = ReceiptAiRepository(),
                currentUserId = "user_a",
                preferencesStore = prefsStore,
                preferenceScopeKey = "uid_user_a",
                currentDateProvider = { fixedNow }
            )
            val collector = backgroundScope.launch { viewModel.viewData.collect {} }
            val prefsCollector = backgroundScope.launch { viewModel.userPreferences.collect {} }
            advanceUntilIdle()

            // Switch dashboard filter to October — spendingLimitStatus must still reflect Nov 2026
            viewModel.setMonthFilter("2026-10")
            advanceUntilIdle()

            val initial = viewModel.viewData.value.spendingLimitStatus
            assertEquals("2026-11", initial.monthKey)
            assertEquals("UYU", initial.currency)
            assertEquals(21_000.0, initial.spentAmount, 0.001)
            assertEquals(UserPreferences.DEFAULT_MONTHLY_SPENDING_LIMIT, initial.limitAmount, 0.001)
            assertEquals(84, initial.percentageUsed)
            assertTrue(initial.isWarning)
            assertEquals(4_000.0, initial.remainingAmount, 0.001)
            assertEquals(mapOf("USD" to 120.0), initial.otherCurrencyTotals)

            // Lower monthly limit below current spent -> exceeded state
            viewModel.setMonthlySpendingLimit(20_000.0)
            advanceUntilIdle()

            val exceeded = viewModel.viewData.value.spendingLimitStatus
            assertEquals(20_000.0, exceeded.limitAmount, 0.001)
            assertTrue(exceeded.isExceeded)
            assertEquals(105, exceeded.percentageUsed)
            assertEquals(1_000.0, exceeded.exceededAmount, 0.001)
            assertEquals(0.0, exceeded.remainingAmount, 0.001)

            // Raise limit comfortably -> within budget state
            viewModel.setMonthlySpendingLimit(40_000.0)
            advanceUntilIdle()
            val ok = viewModel.viewData.value.spendingLimitStatus
            assertEquals(53, ok.percentageUsed)
            assertTrue(!ok.isWarning && !ok.isExceeded)

            collector.cancel()
            prefsCollector.cancel()
        }

    @Test
    fun `UT-40 setSearchQuery filters expenses by store name and multiple date formats`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            store.setExpenses(
                listOf(
                    sampleExpense(
                        id = "e_nov",
                        merchant = "Ferretería Norte",
                        category = ExpenseCategory.TOOLS,
                        monthKey = "2026-11"
                    ).copy(receiptDate = "2026-11-28"),
                    sampleExpense(
                        id = "e_mar",
                        merchant = "Supermercado Disco",
                        category = ExpenseCategory.MEALS,
                        monthKey = "2026-03"
                    ).copy(receiptDate = "2026-03-05")
                )
            )
            val viewModel = ExpensesViewModel(store, ReceiptAiRepository(), "user_a")
            val collector = backgroundScope.launch { viewModel.viewData.collect {} }
            advanceUntilIdle()

            // Filter by store name (case-insensitive)
            viewModel.setSearchQuery("disco")
            advanceUntilIdle()
            assertEquals(listOf("e_mar"), viewModel.viewData.value.filteredExpenses.map { it.id })

            // Filter by ISO date
            viewModel.setSearchQuery("2026-11-28")
            advanceUntilIdle()
            assertEquals(listOf("e_nov"), viewModel.viewData.value.filteredExpenses.map { it.id })

            // Filter by padded dd/MM/yyyy date
            viewModel.setSearchQuery("28/11/2026")
            advanceUntilIdle()
            assertEquals(listOf("e_nov"), viewModel.viewData.value.filteredExpenses.map { it.id })

            // Filter by unpadded d/M/yyyy date
            viewModel.setSearchQuery("5/3/2026")
            advanceUntilIdle()
            assertEquals(listOf("e_mar"), viewModel.viewData.value.filteredExpenses.map { it.id })

            // Filter by Spanish readable date
            viewModel.setSearchQuery("28 nov")
            advanceUntilIdle()
            assertEquals(listOf("e_nov"), viewModel.viewData.value.filteredExpenses.map { it.id })

            // Clearing query restores full receipt list
            viewModel.setSearchQuery("")
            advanceUntilIdle()
            assertEquals(setOf("e_nov", "e_mar"), viewModel.viewData.value.filteredExpenses.map { it.id }.toSet())

            collector.cancel()
        }

    @Test
    fun `UT-44 startEditing updates existing expense, recovers on failure, and syncPendingNow reports feedback`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            val original = sampleExpense(
                id = "edit_1",
                merchant = "Tienda Vieja",
                total = 500.0,
                tax = 90.0,
                currency = "UYU",
                category = ExpenseCategory.CLOTHING,
                monthKey = "2026-11",
                deductible = false,
                syncStatus = SyncStatus.PENDING_CREATE
            )
            store.setExpenses(listOf(original))
            val viewModel = ExpensesViewModel(store, ReceiptAiRepository(), "user_a")
            val collector = backgroundScope.launch { viewModel.viewData.collect {} }
            val events = mutableListOf<String>()
            val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.events.collect { events.add(it) }
            }
            advanceUntilIdle()

            // Start editing clears selectedExpense and populates Reviewing state
            viewModel.selectExpense(original)
            viewModel.startEditing(original)
            assertNull(viewModel.selectedExpense.value)
            val review = viewModel.scanState.value as ScanUiState.Reviewing
            assertEquals("edit_1", review.editingExpenseId)
            assertEquals("Tienda Vieja", review.draft.merchantName)

            val updatedDraft = review.draft.copy(
                merchantName = "Tienda Renovada",
                totalAmount = 1200.0,
                category = ExpenseCategory.TECHNOLOGY,
                receiptDate = "2026-10-12",
                deductible = true,
                notes = "Actualizado",
                lineItemsSummary = listOf("Teclado • UYU 1200.00")
            )

            // Failure preserves Reviewing state so user does not lose edits
            store.nextUpdateResult = Result.failure(IllegalStateException("Fallo de red"))
            viewModel.saveExpense(updatedDraft, editingExpenseId = "edit_1", previewUri = null)
            advanceUntilIdle()
            assertTrue(viewModel.scanState.value is ScanUiState.Reviewing)

            // Success updates store and returns ScanUiState.Idle
            store.nextUpdateResult = null
            viewModel.saveExpense(updatedDraft, editingExpenseId = "edit_1", previewUri = null)
            advanceUntilIdle()
            assertEquals(ScanUiState.Idle, viewModel.scanState.value)

            val updated = (viewModel.viewData.value.uiState as ExpensesUiState.Success).expenses.single()
            assertEquals("Tienda Renovada", updated.merchantName)
            assertEquals(1200.0, updated.totalAmount, 0.001)
            assertEquals(ExpenseCategory.TECHNOLOGY, updated.parsedCategory)
            assertEquals("2026-10", updated.monthKey)

            // Manual sync feedback: synced > 0, nothing pending (0), and sync failure
            store.nextSyncResult = Result.success(2)
            viewModel.syncPendingNow(silent = false)
            advanceUntilIdle()

            store.nextSyncResult = Result.success(0)
            viewModel.syncPendingNow(silent = false)
            advanceUntilIdle()

            store.nextSyncResult = Result.failure(IllegalStateException("Sin conexión"))
            viewModel.syncPendingNow(silent = false)
            advanceUntilIdle()

            assertTrue(events.contains("Fallo de red"))
            assertTrue(events.contains("Gasto actualizado"))
            assertTrue(events.contains("2 gastos sincronizados con Firestore"))
            assertTrue(events.contains("Todo está sincronizado"))
            assertTrue(events.contains("Sin conexión"))

            collector.cancel()
            eventJob.cancel()
        }

    @Test
    fun `UT-45 ViewModel handles delete failure, invalid spending limits, scan sheet lifecycle, and excludes MATERIALS category`() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeExpenseStore()
            store.setExpenses(listOf(sampleExpense("del_1", merchant = "Antel")))
            val viewModel = ExpensesViewModel(store, ReceiptAiRepository(), "user_a")
            val collector = backgroundScope.launch { viewModel.viewData.collect {} }
            val events = mutableListOf<String>()
            val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.events.collect { events.add(it) }
            }
            advanceUntilIdle()

            // Scan picker open & dismiss transitions
            viewModel.openScanPicker()
            assertEquals(ScanUiState.PickingSource, viewModel.scanState.value)
            viewModel.dismissScanSheet()
            assertEquals(ScanUiState.Idle, viewModel.scanState.value)

            // Invalid spending limit values emit error and preserve default 25,000
            viewModel.setMonthlySpendingLimit(0.0)
            viewModel.setMonthlySpendingLimit(-500.0)
            viewModel.setMonthlySpendingLimit(Double.NaN)
            advanceUntilIdle()
            assertEquals(UserPreferences.DEFAULT_MONTHLY_SPENDING_LIMIT, viewModel.userPreferences.value.monthlySpendingLimit, 0.001)
            assertEquals(3, events.count { it == "Ingresa un límite mensual válido mayor a 0." })

            // Delete failure emits error and keeps item intact
            store.nextDeleteResult = Result.failure(IllegalStateException("Permiso denegado"))
            viewModel.deleteExpense("del_1")
            advanceUntilIdle()
            assertTrue(events.contains("Permiso denegado"))
            assertEquals(1, (viewModel.viewData.value.uiState as ExpensesUiState.Success).expenses.size)

            // Verify MATERIALS was removed from active categories while legacy values map safely
            assertTrue(ExpenseCategory.entries.none { it.name == "MATERIALS" })
            assertEquals(ExpenseCategory.OTHER, ExpenseCategory.fromRaw("MATERIALS"))

            collector.cancel()
            eventJob.cancel()
        }
}
