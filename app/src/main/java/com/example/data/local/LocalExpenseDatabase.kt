package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.Expense
import com.example.data.model.SyncStatus
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import java.util.Date

@Entity(tableName = "local_expenses")
data class LocalExpenseEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val merchantName: String,
    val totalAmount: Double,
    val taxAmount: Double,
    val subtotalAmount: Double,
    val currency: String,
    val category: String,
    val receiptDate: String,
    val monthKey: String,
    val projectTag: String?,
    val deductible: Boolean,
    val notes: String?,
    val lineItemsJson: String,
    val source: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val syncStatus: String = SyncStatus.SYNCED.name,
    val lastSyncError: String? = null,
    val recurring: Boolean = false,
    val dueDayOfMonth: Int? = null,
    val attachmentUri: String? = null,
    val attachmentMimeType: String? = null
) {
    fun toDomainModel(): Expense {
        val items = try {
            val array = JSONArray(lineItemsJson)
            (0 until array.length()).mapNotNull { idx ->
                array.optString(idx).takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            emptyList()
        }
        return Expense(
            id = id,
            userId = userId,
            merchantName = merchantName,
            totalAmount = totalAmount,
            taxAmount = taxAmount,
            subtotalAmount = subtotalAmount,
            currency = currency,
            category = category,
            receiptDate = receiptDate,
            monthKey = monthKey,
            projectTag = projectTag,
            deductible = deductible,
            notes = notes,
            lineItemsSummary = items,
            source = source,
            recurring = recurring,
            dueDayOfMonth = dueDayOfMonth,
            attachmentUri = attachmentUri,
            attachmentMimeType = attachmentMimeType,
            createdAt = Timestamp(Date(createdAtMillis)),
            updatedAt = Timestamp(Date(updatedAtMillis)),
            syncStatus = syncStatus
        )
    }
}

@Dao
interface LocalExpenseDao {
    @Query(
        "SELECT * FROM local_expenses WHERE userId = :userId AND syncStatus != 'PENDING_DELETE' " +
            "ORDER BY receiptDate DESC, createdAtMillis DESC"
    )
    fun observeVisibleExpenses(userId: String): Flow<List<LocalExpenseEntity>>

    @Query("SELECT COUNT(*) FROM local_expenses WHERE userId = :userId AND syncStatus != 'SYNCED'")
    fun observePendingSyncCount(userId: String): Flow<Int>

    @Query("SELECT * FROM local_expenses WHERE userId = :userId")
    suspend fun getAllForUser(userId: String): List<LocalExpenseEntity>

    @Query("SELECT * FROM local_expenses WHERE userId = :userId AND syncStatus != 'SYNCED'")
    suspend fun getPendingForUser(userId: String): List<LocalExpenseEntity>

    @Query("SELECT * FROM local_expenses WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getExpenseById(id: String, userId: String): LocalExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(entity: LocalExpenseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpenses(entities: List<LocalExpenseEntity>)

    @Query("DELETE FROM local_expenses WHERE id = :id AND userId = :userId")
    suspend fun deleteExpense(id: String, userId: String)
}

@Database(
    entities = [LocalExpenseEntity::class, Receipt::class],
    version = 4,
    exportSchema = false
)
abstract class TicketFlowDatabase : RoomDatabase() {
    abstract fun localExpenseDao(): LocalExpenseDao

    companion object {
        @Volatile
        private var INSTANCE: TicketFlowDatabase? = null

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE local_expenses ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'SYNCED'"
                )
                db.execSQL(
                    "ALTER TABLE local_expenses ADD COLUMN lastSyncError TEXT"
                )
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `receipts` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`date` TEXT NOT NULL, " +
                        "`amount` REAL NOT NULL, " +
                        "`store_name` TEXT NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`currency` TEXT NOT NULL, " +
                        "`notes` TEXT, " +
                        "`is_synced` INTEGER NOT NULL, " +
                        "`created_at` INTEGER NOT NULL)"
                )
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE local_expenses ADD COLUMN recurring INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE local_expenses ADD COLUMN dueDayOfMonth INTEGER"
                )
                db.execSQL(
                    "ALTER TABLE local_expenses ADD COLUMN attachmentUri TEXT"
                )
                db.execSQL(
                    "ALTER TABLE local_expenses ADD COLUMN attachmentMimeType TEXT"
                )
            }
        }

        fun getInstance(context: Context): TicketFlowDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TicketFlowDatabase::class.java,
                    "ticketflow_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
