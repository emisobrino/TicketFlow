package com.example.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.SyncStatus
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalExpenseDaoAndMigrationTest {

    private lateinit var context: Context
    private lateinit var db: TicketFlowDatabase
    private lateinit var dao: LocalExpenseDao

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TicketFlowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.localExpenseDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(
        id: String,
        userId: String,
        syncStatus: SyncStatus = SyncStatus.SYNCED
    ) = LocalExpenseEntity(
        id = id,
        userId = userId,
        merchantName = "Comercio $id",
        totalAmount = 12.50,
        taxAmount = 2.00,
        subtotalAmount = 10.50,
        currency = "USD",
        category = "TOOLS",
        receiptDate = "2026-11-28",
        monthKey = "2026-11",
        projectTag = null,
        deductible = true,
        notes = null,
        lineItemsJson = "[\"Cable • USD 10.50\"]",
        source = "MANUAL",
        createdAtMillis = 1_700_000_000_000L,
        updatedAtMillis = 1_700_000_000_000L,
        syncStatus = syncStatus.name
    )

    @Test
    fun `UT-11 isolates records by userId, hides PENDING_DELETE, and counts pending syncs accurately`() = runTest {
        dao.upsertExpenses(
            listOf(
                entity("1", "user_a", SyncStatus.PENDING_CREATE),
                entity("2", "user_a", SyncStatus.PENDING_DELETE),
                entity("3", "user_a", SyncStatus.SYNCED),
                entity("4", "local_test_user", SyncStatus.PENDING_UPDATE)
            )
        )

        val visibleA = dao.observeVisibleExpenses("user_a").first()
        assertEquals(listOf("1", "3"), visibleA.map { it.id }.sorted())
        assertEquals(2, dao.observePendingSyncCount("user_a").first())

        val visibleLocal = dao.observeVisibleExpenses("local_test_user").first()
        assertEquals(listOf("4"), visibleLocal.map { it.id })
        assertEquals(1, dao.observePendingSyncCount("local_test_user").first())
    }

    @Test
    fun `UT-11 SQLite v1 migrates cleanly to v3 preserving expenses and creating receipts table`() {
        val dbName = "migration_test.db"
        context.deleteDatabase(dbName)

        // Create version 1 schema manually without syncStatus / lastSyncError
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `local_expenses` (" +
                                "`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `merchantName` TEXT NOT NULL, " +
                                "`totalAmount` REAL NOT NULL, `taxAmount` REAL NOT NULL, `subtotalAmount` REAL NOT NULL, " +
                                "`currency` TEXT NOT NULL, `category` TEXT NOT NULL, `receiptDate` TEXT NOT NULL, " +
                                "`monthKey` TEXT NOT NULL, `projectTag` TEXT, `deductible` INTEGER NOT NULL, " +
                                "`notes` TEXT, `lineItemsJson` TEXT NOT NULL, `source` TEXT NOT NULL, " +
                                "`createdAtMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL, " +
                                "PRIMARY KEY(`id`))"
                        )
                        db.execSQL(
                            "INSERT INTO local_expenses VALUES (" +
                                "'legacy_1', 'user_legacy', 'Ferreteria V1', 12.5, 2.0, 10.5, " +
                                "'USD', 'MATERIALS', '2026-11-01', '2026-11', NULL, 1, NULL, '[]', 'MANUAL', 1000, 1000)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()

        // Re-open with Room + registered migrations 1->2->3->4
        val migratedDb = Room.databaseBuilder(context, TicketFlowDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(
                TicketFlowDatabase.MIGRATION_1_2,
                TicketFlowDatabase.MIGRATION_2_3,
                TicketFlowDatabase.MIGRATION_3_4
            )
            .build()

        val migrated = migratedDb.localExpenseDao().let { migratedDao ->
            kotlinx.coroutines.runBlocking { migratedDao.getAllForUser("user_legacy") }
        }
        assertEquals(1, migrated.size)
        assertEquals("Ferreteria V1", migrated.first().merchantName)
        assertEquals(SyncStatus.SYNCED.name, migrated.first().syncStatus)
        assertEquals(false, migrated.first().recurring)
        assertEquals(null, migrated.first().dueDayOfMonth)
        assertEquals(null, migrated.first().attachmentUri)

        // Verify receipts table exists in v4
        val cursor = migratedDb.openHelper.readableDatabase.query(
            "SELECT name FROM sqlite_master WHERE type='table' AND name='receipts'"
        )
        assertTrue(cursor.moveToFirst())
        cursor.close()
        migratedDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `UT-54 Room v4 persists recurring schedule and attachment metadata`() = runTest {
        val recurringEntity = entity("rec_1", "user_a").copy(
            recurring = true,
            dueDayOfMonth = 10,
            attachmentUri = "file:///data/user/0/com.example/files/receipts/ute.pdf",
            attachmentMimeType = "application/pdf"
        )
        dao.upsertExpense(recurringEntity)

        val loaded = dao.observeVisibleExpenses("user_a").first().single().toDomainModel()
        assertTrue(loaded.recurring)
        assertEquals(10, loaded.dueDayOfMonth)
        assertEquals("file:///data/user/0/com.example/files/receipts/ute.pdf", loaded.attachmentUri)
        assertEquals("application/pdf", loaded.attachmentMimeType)
    }
}
