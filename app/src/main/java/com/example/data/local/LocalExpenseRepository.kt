package com.example.data.local

import android.content.Context
import android.net.Uri
import com.example.data.model.Expense
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSummary
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.SyncStatus
import com.example.data.repository.ExpenseDataSupport
import com.example.data.repository.ExpenseStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.json.JSONArray

class LocalExpenseRepository(
    private val dao: LocalExpenseDao
) : ExpenseStore {

    constructor(context: Context) : this(
        TicketFlowDatabase.getInstance(context).localExpenseDao()
    )

    override fun observeExpenses(userId: String): Flow<List<Expense>> {
        return dao.observeVisibleExpenses(userId).map { entities ->
            entities.map { entity -> entity.toDomainModel() }
        }
    }

    override fun observePendingSyncCount(userId: String): Flow<Int> = flowOf(0)

    override suspend fun syncPending(userId: String): Result<Int> = Result.success(0)

    override suspend fun addExpense(userId: String, draft: ExpenseDraftInput): Result<String> {
        return try {
            val normalized = ExpenseDataSupport.validateAndNormalize(draft)
            val id = java.util.UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val entity = LocalExpenseEntity(
                id = id,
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
                lineItemsJson = JSONArray(normalized.lineItemsSummary).toString(),
                source = normalized.source.name,
                createdAtMillis = now,
                updatedAtMillis = now,
                syncStatus = SyncStatus.SYNCED.name,
                recurring = normalized.recurring,
                dueDayOfMonth = normalized.dueDayOfMonth,
                attachmentUri = normalized.attachmentUri,
                attachmentMimeType = normalized.attachmentMimeType
            )
            dao.upsertExpense(entity)
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateExpense(
        userId: String,
        expenseId: String,
        draft: ExpenseDraftInput
    ): Result<Unit> {
        return try {
            require(expenseId.isNotBlank()) { "El ID del gasto no puede estar vacío." }
            val existing = dao.getExpenseById(expenseId, userId)
                ?: return Result.failure(IllegalStateException("No se encontró el gasto local."))
            val normalized = ExpenseDataSupport.validateAndNormalize(draft)
            val updated = existing.copy(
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
                lineItemsJson = JSONArray(normalized.lineItemsSummary).toString(),
                updatedAtMillis = System.currentTimeMillis(),
                recurring = normalized.recurring,
                dueDayOfMonth = normalized.dueDayOfMonth,
                attachmentUri = normalized.attachmentUri,
                attachmentMimeType = normalized.attachmentMimeType
            )
            dao.upsertExpense(updated)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> {
        return try {
            dao.deleteExpense(expenseId, userId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun exportExpensesToCsv(
        context: Context,
        expenses: List<Expense>,
        fileLabel: String
    ): Result<Uri> = ExpenseDataSupport.exportToCsv(context, expenses, fileLabel)

    override suspend fun exportExpensesToPdf(
        context: Context,
        expenses: List<Expense>,
        summary: ExpenseSummary,
        filters: ExportFilterSnapshot,
        fileLabel: String
    ): Result<Uri> = ExpenseDataSupport.exportToPdf(context, expenses, summary, filters, fileLabel)
}
