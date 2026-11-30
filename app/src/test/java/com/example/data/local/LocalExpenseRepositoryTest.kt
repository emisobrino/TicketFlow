package com.example.data.local

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.ExportFormat
import com.example.data.model.SyncStatus
import com.example.testutil.clearFileProviderCache
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalExpenseRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: TicketFlowDatabase
    private lateinit var repository: LocalExpenseRepository

    @Before
    fun setUp() {
        clearFileProviderCache()
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TicketFlowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LocalExpenseRepository(db.localExpenseDao())
    }

    @After
    fun tearDown() {
        db.close()
        clearFileProviderCache()
    }

    @Test
    fun `UT-42 LocalExpenseRepository performs full CRUD, user isolation, current-month totals, and validation`() =
        runTest {
            val draft1 = ExpenseDraftInput(
                merchantName = "  UTE Montevideo  ",
                totalAmount = 2450.555,
                taxAmount = 441.10,
                subtotalAmount = 2009.46,
                currency = "uyu",
                category = ExpenseCategory.SERVICES,
                receiptDate = "2026-11-28",
                projectTag = "Oficina Centro",
                deductible = true,
                notes = "Factura luz",
                lineItemsSummary = listOf("Consumo residencial", "   "),
                source = ExpenseSource.AI_SCAN
            )
            val addResult = repository.addExpense("local_user_1", draft1)
            assertTrue(addResult.isSuccess)
            val id1 = addResult.getOrThrow()

            // Validation rejects blank merchant and invalid ISO date
            val invalidMerchant = repository.addExpense(
                "local_user_1",
                draft1.copy(merchantName = "   ")
            )
            assertTrue(invalidMerchant.isFailure)

            val invalidDate = repository.addExpense(
                "local_user_1",
                draft1.copy(receiptDate = "2026-02-30")
            )
            assertTrue(invalidDate.isFailure)

            // Another user's expense does not leak into local_user_1
            val addOtherUser = repository.addExpense(
                "local_user_2",
                draft1.copy(merchantName = "Otro Usuario", totalAmount = 999.0, currency = "USD")
            )
            assertTrue(addOtherUser.isSuccess)

            // Verify persisted & normalized values
            val user1List = repository.observeExpenses("local_user_1").first()
            assertEquals(1, user1List.size)
            val created = user1List.first()
            assertEquals(id1, created.id)
            assertEquals("UTE Montevideo", created.merchantName)
            assertEquals(2450.56, created.totalAmount, 0.001)
            assertEquals("UYU", created.currency)
            assertEquals("2026-11", created.monthKey)
            assertEquals(listOf("Consumo residencial"), created.lineItemsSummary)
            assertEquals(SyncStatus.SYNCED, created.parsedSyncStatus)
            assertEquals(0, repository.observePendingSyncCount("local_user_1").first())

            // Current month totals by currency
            val novTotals = repository.observeCurrentMonthTotals("local_user_1", "2026-11").first()
            assertEquals(mapOf("UYU" to 2450.56), novTotals)

            // Update existing expense
            val updatedDraft = draft1.copy(
                merchantName = "Antel Fibra",
                totalAmount = 1890.0,
                taxAmount = 340.20,
                subtotalAmount = 1549.80,
                category = ExpenseCategory.TECHNOLOGY,
                receiptDate = "2026-10-15",
                deductible = false
            )
            val updateRes = repository.updateExpense("local_user_1", id1, updatedDraft)
            assertTrue(updateRes.isSuccess)

            val afterUpdate = repository.observeExpenses("local_user_1").first()
            assertEquals(1, afterUpdate.size)
            assertEquals("Antel Fibra", afterUpdate.first().merchantName)
            assertEquals("2026-10", afterUpdate.first().monthKey)
            assertEquals(ExpenseCategory.TECHNOLOGY, afterUpdate.first().parsedCategory)

            // Missing expense update returns failure
            val missingUpdate = repository.updateExpense("local_user_1", "non_existent", updatedDraft)
            assertTrue(missingUpdate.isFailure)

            // Export CSV & save locally through ExpenseStore interface
            val csvUriResult = repository.exportExpensesToCsv(context, afterUpdate, "2026-10")
            assertTrue(csvUriResult.isSuccess)

            val outDir = File(context.cacheDir, "local_repo_export").apply { mkdirs() }
            val outFile = File(outDir, "local_export.csv")
            val saveRes = repository.saveReportToLocalUri(
                context = context,
                targetUri = Uri.fromFile(outFile),
                format = ExportFormat.CSV,
                expenses = afterUpdate,
                summary = com.example.data.model.ExpenseSummary(),
                filters = ExportFilterSnapshot(periodLabel = "Oct 2026", reportTitle = "Local Repo Test")
            )
            assertTrue(saveRes.isSuccess)
            assertTrue(outFile.readText(Charsets.UTF_8).contains("Antel Fibra"))

            // Delete removes expense for local_user_1 while preserving local_user_2
            val deleteRes = repository.deleteExpense("local_user_1", id1)
            assertTrue(deleteRes.isSuccess)
            assertTrue(repository.observeExpenses("local_user_1").first().isEmpty())
            assertEquals(1, repository.observeExpenses("local_user_2").first().size)
        }
}
