package com.example.testutil

import android.content.Context
import android.net.Uri
import com.example.data.model.Expense
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSummary
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.SyncStatus
import com.example.data.repository.ExpenseDataSupport
import com.example.data.repository.ExpenseStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import androidx.core.content.FileProvider
import org.junit.rules.TestWatcher
import org.junit.runner.Description

fun clearFileProviderCache() {
    runCatching {
        val field = FileProvider::class.java.getDeclaredField("sCache")
        field.isAccessible = true
        val cache = field.get(null) as? MutableMap<*, *>
        cache?.clear()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher()
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

class FakeExpenseStore : ExpenseStore {
    private val itemsFlow = MutableStateFlow<List<Expense>>(emptyList())

    var nextAddResult: Result<String>? = null
    var nextUpdateResult: Result<Unit>? = null
    var nextDeleteResult: Result<Unit>? = null
    var nextSyncResult: Result<Int> = Result.success(0)
    var onSyncStarted: (suspend () -> Unit)? = null

    var syncCallCount = 0
        private set
    val addedDrafts = mutableListOf<Pair<String, ExpenseDraftInput>>()
    val deletedIds = mutableListOf<Pair<String, String>>()

    fun setExpenses(expenses: List<Expense>) {
        itemsFlow.value = expenses
    }

    override fun observeExpenses(userId: String): Flow<List<Expense>> =
        itemsFlow.map { list ->
            list.filter { it.userId == userId && it.parsedSyncStatus != SyncStatus.PENDING_DELETE }
        }

    override fun observePendingSyncCount(userId: String): Flow<Int> =
        itemsFlow.map { list ->
            list.count { it.userId == userId && it.parsedSyncStatus != SyncStatus.SYNCED }
        }

    override suspend fun syncPending(userId: String): Result<Int> {
        syncCallCount++
        onSyncStarted?.invoke()
        return nextSyncResult
    }

    override suspend fun addExpense(userId: String, draft: ExpenseDraftInput): Result<String> {
        addedDrafts.add(userId to draft)
        nextAddResult?.let { return it }
        val normalized = ExpenseDataSupport.validateAndNormalize(draft)
        val newId = "fake_${itemsFlow.value.size + 1}"
        val expense = Expense(
            id = newId,
            userId = userId,
            merchantName = normalized.merchantName,
            totalAmount = normalized.totalAmount,
            taxAmount = normalized.taxAmount,
            subtotalAmount = normalized.subtotalAmount,
            currency = normalized.currency,
            category = normalized.category.name,
            receiptDate = normalized.receiptDate,
            monthKey = normalized.monthKey,
            projectTag = normalized.projectTag,
            deductible = normalized.deductible,
            notes = normalized.notes,
            lineItemsSummary = normalized.lineItemsSummary,
            source = normalized.source.name,
            recurring = normalized.recurring,
            dueDayOfMonth = normalized.dueDayOfMonth,
            attachmentUri = normalized.attachmentUri,
            attachmentMimeType = normalized.attachmentMimeType,
            syncStatus = SyncStatus.SYNCED.name
        )
        itemsFlow.value = itemsFlow.value + expense
        return Result.success(newId)
    }

    override suspend fun updateExpense(
        userId: String,
        expenseId: String,
        draft: ExpenseDraftInput
    ): Result<Unit> {
        nextUpdateResult?.let { return it }
        val normalized = ExpenseDataSupport.validateAndNormalize(draft)
        itemsFlow.value = itemsFlow.value.map { existing ->
            if (existing.id == expenseId && existing.userId == userId) {
                existing.copy(
                    merchantName = normalized.merchantName,
                    totalAmount = normalized.totalAmount,
                    taxAmount = normalized.taxAmount,
                    subtotalAmount = normalized.subtotalAmount,
                    currency = normalized.currency,
                    category = normalized.category.name,
                    receiptDate = normalized.receiptDate,
                    monthKey = normalized.monthKey,
                    projectTag = normalized.projectTag,
                    deductible = normalized.deductible,
                    notes = normalized.notes,
                    lineItemsSummary = normalized.lineItemsSummary,
                    recurring = normalized.recurring,
                    dueDayOfMonth = normalized.dueDayOfMonth,
                    attachmentUri = normalized.attachmentUri,
                    attachmentMimeType = normalized.attachmentMimeType
                )
            } else {
                existing
            }
        }
        return Result.success(Unit)
    }

    override suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> {
        deletedIds.add(userId to expenseId)
        nextDeleteResult?.let { return it }
        itemsFlow.value = itemsFlow.value.filterNot { it.id == expenseId && it.userId == userId }
        return Result.success(Unit)
    }

    override suspend fun exportExpensesToCsv(
        context: Context,
        expenses: List<Expense>,
        fileLabel: String
    ): Result<Uri> = Result.failure(UnsupportedOperationException("Fake CSV export"))

    override suspend fun exportExpensesToPdf(
        context: Context,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot,
        fileLabel: String
    ): Result<Uri> = Result.failure(UnsupportedOperationException("Fake PDF export"))
}
