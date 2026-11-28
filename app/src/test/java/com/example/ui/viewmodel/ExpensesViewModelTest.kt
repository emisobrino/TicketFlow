package com.example.ui.viewmodel

import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.example.data.model.SyncStatus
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
        category: ExpenseCategory = ExpenseCategory.MATERIALS,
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
        currency = "USD",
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
                    sampleExpense("e1", total = 100.0, tax = 16.0, category = ExpenseCategory.MATERIALS, monthKey = "2026-11", deductible = true),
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
}
