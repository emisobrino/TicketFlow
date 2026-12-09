package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.local.LocalExpenseDao
import com.example.data.local.LocalExpenseEntity
import com.example.data.local.TicketFlowDatabase
import com.example.data.model.Expense
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSummary
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.SyncStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import java.util.UUID

class ExpenseRepository(
    private val db: FirebaseFirestore,
    private val dao: LocalExpenseDao,
    private val auth: FirebaseAuth = Firebase.auth
) : ExpenseStore {

    private val syncMutex = Mutex()

    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        dao = TicketFlowDatabase.getInstance(context).localExpenseDao()
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Debes iniciar sesión con Google para sincronizar gastos.")
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("La sesión activa cambió; operación cancelada.")
        }
        return uid
    }

    override fun observeExpenses(userId: String): Flow<List<Expense>> = channelFlow {
        require(userId.isNotBlank()) { "El identificador de usuario no puede estar vacío." }
        val uid = requireUserId(userId)
        val path = "users/$uid/expenses"

        // Mirror Firestore updates into Room cache while preserving locally pending mutations
        launch {
            db.collection("users").document(uid).collection("expenses")
                .snapshots()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    if (firestoreError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        firestoreError?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
                    ) {
                        close(error)
                    }
                }
                .collect { snapshot ->
                    val remoteExpenses = snapshot.toObjects(
                        Expense::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    reconcileRemoteSnapshot(uid, remoteExpenses)
                }
        }

        // Emit reactive Room state (includes temporary PENDING_* entries immediately)
        dao.observeVisibleExpenses(uid).collect { entities ->
            send(entities.map { it.toDomainModel() })
        }
    }

    override fun observeCurrentMonthTotals(
        userId: String,
        monthKey: String
    ): Flow<Map<String, Double>> {
        require(userId.isNotBlank()) { "El identificador de usuario no puede estar vacío." }
        require(monthKey.matches(Regex("^[0-9]{4}-[0-9]{2}$"))) {
            "El mes debe tener formato AAAA-MM."
        }
        val uid = requireUserId(userId)
        val path = "users/$uid/expenses"

        return db.collection("users")
            .document(uid)
            .collection("expenses")
            .whereEqualTo("monthKey", monthKey)
            .snapshots()
            .map { snapshot ->
                val firestoreExpenses = snapshot.toObjects(
                    Expense::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                ExpenseDataSupport.sumTotalsByCurrency(firestoreExpenses, monthKey)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    override fun observePendingSyncCount(userId: String): Flow<Int> =
        dao.observePendingSyncCount(userId)

    override suspend fun addExpense(userId: String, draft: ExpenseDraftInput): Result<String> {
        return try {
            val uid = requireUserId(userId)
            val normalized = ExpenseDataSupport.validateAndNormalize(draft)
            val docId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()

            // Stage in Room first so data is persisted locally even offline
            val stagedEntity = LocalExpenseEntity(
                id = docId,
                userId = uid,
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
                syncStatus = SyncStatus.PENDING_CREATE.name,
                lastSyncError = null,
                recurring = normalized.recurring,
                dueDayOfMonth = normalized.dueDayOfMonth,
                attachmentUri = normalized.attachmentUri,
                attachmentMimeType = normalized.attachmentMimeType
            )
            dao.upsertExpense(stagedEntity)

            // Attempt immediate sync to Firestore; keep staged in Room if offline/failed
            syncSingleEntity(uid, stagedEntity)
            Result.success(docId)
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
            val uid = requireUserId(userId)
            require(expenseId.isNotBlank()) { "El ID del gasto no puede estar vacío." }
            val normalized = ExpenseDataSupport.validateAndNormalize(draft)
            val existing = dao.getExpenseById(expenseId, uid)
            val nextStatus = if (existing?.syncStatus == SyncStatus.PENDING_CREATE.name) {
                SyncStatus.PENDING_CREATE.name
            } else {
                SyncStatus.PENDING_UPDATE.name
            }
            val now = System.currentTimeMillis()
            val stagedUpdate = LocalExpenseEntity(
                id = expenseId,
                userId = uid,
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
                source = existing?.source ?: normalized.source.name,
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now,
                syncStatus = nextStatus,
                lastSyncError = null,
                recurring = normalized.recurring,
                dueDayOfMonth = normalized.dueDayOfMonth,
                attachmentUri = normalized.attachmentUri,
                attachmentMimeType = normalized.attachmentMimeType
            )
            dao.upsertExpense(stagedUpdate)

            syncSingleEntity(uid, stagedUpdate)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> {
        return try {
            val uid = requireUserId(userId)
            require(expenseId.isNotBlank()) { "El ID del gasto no puede estar vacío." }
            val existing = dao.getExpenseById(expenseId, uid)
            if (existing?.syncStatus == SyncStatus.PENDING_CREATE.name) {
                dao.deleteExpense(expenseId, uid)
                return Result.success(Unit)
            }

            if (existing != null) {
                val stagedDelete = existing.copy(
                    syncStatus = SyncStatus.PENDING_DELETE.name,
                    updatedAtMillis = System.currentTimeMillis(),
                    lastSyncError = null
                )
                dao.upsertExpense(stagedDelete)
                syncSingleEntity(uid, stagedDelete)
            } else {
                val docRef = db.collection("users").document(uid).collection("expenses").document(expenseId)
                docRef.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$userId/expenses/$expenseId")
            Result.failure(e)
        }
    }

    override suspend fun syncPending(userId: String): Result<Int> {
        return try {
            val uid = requireUserId(userId)
            val pending = dao.getPendingForUser(uid)
            if (pending.isEmpty()) return Result.success(0)

            var syncedCount = 0
            var firstFailure: Throwable? = null
            for (entity in pending) {
                val result = syncSingleEntity(uid, entity)
                if (result.isSuccess) {
                    syncedCount++
                } else if (firstFailure == null) {
                    firstFailure = result.exceptionOrNull()
                }
            }
            if (firstFailure != null && syncedCount == 0) {
                Result.failure(firstFailure)
            } else {
                Result.success(syncedCount)
            }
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

    private suspend fun reconcileRemoteSnapshot(uid: String, remoteExpenses: List<Expense>) {
        syncMutex.withLock {
            val localById = dao.getAllForUser(uid).associateBy { it.id }
            val remoteIds = remoteExpenses.map { it.id }.toSet()

            val toUpsert = remoteExpenses.mapNotNull { remote ->
                val local = localById[remote.id]
                // Never overwrite items with pending local changes
                if (local != null && local.syncStatus != SyncStatus.SYNCED.name) {
                    null
                } else {
                    LocalExpenseEntity(
                        id = remote.id,
                        userId = uid,
                        merchantName = remote.merchantName,
                        totalAmount = remote.totalAmount,
                        taxAmount = remote.taxAmount,
                        subtotalAmount = remote.subtotalAmount,
                        currency = remote.currency,
                        category = remote.category,
                        receiptDate = remote.receiptDate,
                        monthKey = remote.monthKey,
                        projectTag = remote.projectTag,
                        deductible = remote.deductible,
                        notes = remote.notes,
                        lineItemsJson = JSONArray(remote.lineItemsSummary).toString(),
                        source = remote.source,
                        createdAtMillis = remote.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                        updatedAtMillis = remote.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                        syncStatus = SyncStatus.SYNCED.name,
                        lastSyncError = null,
                        recurring = remote.recurring,
                        dueDayOfMonth = remote.dueDayOfMonth,
                        attachmentUri = remote.attachmentUri ?: local?.attachmentUri,
                        attachmentMimeType = remote.attachmentMimeType ?: local?.attachmentMimeType
                    )
                }
            }
            if (toUpsert.isNotEmpty()) {
                dao.upsertExpenses(toUpsert)
            }

            // Remove local SYNCED rows that were deleted remotely
            localById.values
                .filter { it.syncStatus == SyncStatus.SYNCED.name && it.id !in remoteIds }
                .forEach { deleted -> dao.deleteExpense(deleted.id, uid) }
        }
    }

    private suspend fun syncSingleEntity(uid: String, entity: LocalExpenseEntity): Result<Unit> {
        return syncMutex.withLock {
            val docRef = db.collection("users").document(uid).collection("expenses").document(entity.id)
            val docPath = docRef.path
            val status = SyncStatus.fromRaw(entity.syncStatus)

            try {
                when (status) {
                    SyncStatus.SYNCED -> Unit

                    SyncStatus.PENDING_CREATE -> {
                        val items = parseLineItems(entity.lineItemsJson)
                        val payload = mutableMapOf<String, Any?>(
                            "userId" to uid,
                            "merchantName" to entity.merchantName,
                            "totalAmount" to entity.totalAmount,
                            "taxAmount" to entity.taxAmount,
                            "subtotalAmount" to entity.subtotalAmount,
                            "currency" to entity.currency,
                            "category" to entity.category,
                            "receiptDate" to entity.receiptDate,
                            "monthKey" to entity.monthKey,
                            "deductible" to entity.deductible,
                            "source" to entity.source,
                            "lineItemsSummary" to items,
                            "projectTag" to entity.projectTag?.takeIf { it.isNotBlank() },
                            "notes" to entity.notes?.takeIf { it.isNotBlank() },
                            "recurring" to entity.recurring,
                            "dueDayOfMonth" to entity.dueDayOfMonth?.takeIf { entity.recurring && it in 1..31 },
                            "attachmentUri" to entity.attachmentUri?.takeIf { it.isNotBlank() }?.take(500),
                            "attachmentMimeType" to entity.attachmentMimeType?.takeIf { it.isNotBlank() }?.take(100),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        ).filterValues { it != null } as Map<String, Any>

                        docRef.set(payload).await()
                        dao.upsertExpense(
                            entity.copy(
                                syncStatus = SyncStatus.SYNCED.name,
                                lastSyncError = null
                            )
                        )
                    }

                    SyncStatus.PENDING_UPDATE -> {
                        val items = parseLineItems(entity.lineItemsJson)
                        val updates = mapOf<String, Any>(
                            "merchantName" to entity.merchantName,
                            "totalAmount" to entity.totalAmount,
                            "taxAmount" to entity.taxAmount,
                            "subtotalAmount" to entity.subtotalAmount,
                            "currency" to entity.currency,
                            "category" to entity.category,
                            "receiptDate" to entity.receiptDate,
                            "monthKey" to entity.monthKey,
                            "deductible" to entity.deductible,
                            "lineItemsSummary" to items,
                            "projectTag" to (entity.projectTag?.takeIf { it.isNotBlank() } ?: FieldValue.delete()),
                            "notes" to (entity.notes?.takeIf { it.isNotBlank() } ?: FieldValue.delete()),
                            "recurring" to entity.recurring,
                            "dueDayOfMonth" to (entity.dueDayOfMonth?.takeIf { entity.recurring && it in 1..31 } ?: FieldValue.delete()),
                            "attachmentUri" to (entity.attachmentUri?.takeIf { it.isNotBlank() }?.take(500) ?: FieldValue.delete()),
                            "attachmentMimeType" to (entity.attachmentMimeType?.takeIf { it.isNotBlank() }?.take(100) ?: FieldValue.delete()),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        docRef.update(updates).await()
                        dao.upsertExpense(
                            entity.copy(
                                syncStatus = SyncStatus.SYNCED.name,
                                lastSyncError = null
                            )
                        )
                    }

                    SyncStatus.PENDING_DELETE -> {
                        docRef.delete().await()
                        dao.deleteExpense(entity.id, uid)
                    }
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val op = when (status) {
                    SyncStatus.PENDING_CREATE -> OperationType.CREATE
                    SyncStatus.PENDING_UPDATE -> OperationType.UPDATE
                    SyncStatus.PENDING_DELETE -> OperationType.DELETE
                    SyncStatus.SYNCED -> OperationType.WRITE
                }
                handleFirestoreError(e, op, docPath)
                dao.upsertExpense(entity.copy(lastSyncError = e.localizedMessage))
                Result.failure(e)
            }
        }
    }

    private fun parseLineItems(lineItemsJson: String): List<String> {
        return try {
            val array = JSONArray(lineItemsJson)
            (0 until array.length()).mapNotNull { idx ->
                array.optString(idx).takeIf { it.isNotBlank() }
            }.take(25)
        } catch (_: Exception) {
            emptyList()
        }
    }
}
