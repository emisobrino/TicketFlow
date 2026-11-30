package com.example.data.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CurrencyCatalog
import com.example.data.model.ExportFormat
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserPreferencesStoreTest {

    @Test
    fun `UT-19 shared currency catalog exposes exact 11 ISO 4217 currencies and partitions favorites first`() {
        val codes = CurrencyCatalog.currencies.map { it.code }
        assertEquals(
            listOf("USD", "EUR", "UYU", "GBP", "ARS", "BRL", "CLP", "PYG", "PEN", "COP", "MXN"),
            codes
        )
        assertTrue(CurrencyCatalog.currencies.all { it.nameEs.isNotBlank() })

        val dropdown = CurrencyCatalog.partitionForDropdown(
            favoriteCodes = setOf("UYU", "MXN"),
            currentCode = "CAD"
        )
        assertEquals("CAD", dropdown.outsideCatalogCode)
        assertEquals(listOf("UYU", "MXN"), dropdown.favorites.map { it.code })
        assertEquals(9, dropdown.remainingAll.size)
        assertFalse(dropdown.remainingAll.any { it.code in setOf("UYU", "MXN") })

        val dropdownInCatalog = CurrencyCatalog.partitionForDropdown(
            favoriteCodes = setOf("EUR"),
            currentCode = "EUR"
        )
        assertNull(dropdownInCatalog.outsideCatalogCode)
        assertEquals(listOf("EUR"), dropdownInCatalog.favorites.map { it.code })
    }

    @Test
    fun `UT-20 preferences persist offline separated by Google UID and local mode and reset only active scope`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scopeUidA = SharedPreferencesUserPreferencesStore.scopeKey("google_uid_a", isLocalTest = false)
        val scopeUidB = SharedPreferencesUserPreferencesStore.scopeKey("google_uid_b", isLocalTest = false)
        val scopeLocal = SharedPreferencesUserPreferencesStore.scopeKey("local_test_user", isLocalTest = true)

        val store1 = SharedPreferencesUserPreferencesStore(context)
        store1.resetPreferences(scopeUidA)
        store1.resetPreferences(scopeUidB)
        store1.resetPreferences(scopeLocal)

        store1.setDefaultCurrency(scopeUidA, "USD")
        store1.toggleFavoriteCurrency(scopeUidA, "UYU")
        store1.toggleFavoriteCurrency(scopeUidA, "EUR")
        store1.setPreferredExportFormat(scopeUidA, ExportFormat.PDF)

        store1.setDefaultCurrency(scopeLocal, "MXN")
        store1.toggleFavoriteCurrency(scopeLocal, "ARS")
        store1.setPreferredExportFormat(scopeLocal, ExportFormat.CSV)

        // New store instance simulates app restart offline
        val store2 = SharedPreferencesUserPreferencesStore(context)
        val prefsA = store2.getPreferences(scopeUidA)
        val prefsB = store2.getPreferences(scopeUidB)
        val prefsLocal = store2.getPreferences(scopeLocal)

        assertEquals("USD", prefsA.defaultCurrency)
        assertEquals(setOf("UYU", "EUR"), prefsA.favoriteCurrencies)
        assertEquals(ExportFormat.PDF, prefsA.preferredExportFormat)

        assertEquals("UYU", prefsB.defaultCurrency)
        assertTrue(prefsB.favoriteCurrencies.isEmpty())
        assertEquals(ExportFormat.CSV, prefsB.preferredExportFormat)

        assertEquals("MXN", prefsLocal.defaultCurrency)
        assertEquals(setOf("ARS"), prefsLocal.favoriteCurrencies)
        assertEquals(ExportFormat.CSV, prefsLocal.preferredExportFormat)

        // Reset only scopeUidA; scopeLocal must remain untouched
        store2.resetPreferences(scopeUidA)
        val afterResetA = store2.getPreferences(scopeUidA)
        assertEquals("UYU", afterResetA.defaultCurrency)
        assertTrue(afterResetA.favoriteCurrencies.isEmpty())
        assertEquals(ExportFormat.CSV, afterResetA.preferredExportFormat)

        val afterResetLocal = store2.getPreferences(scopeLocal)
        assertEquals("MXN", afterResetLocal.defaultCurrency)
        assertEquals(setOf("ARS"), afterResetLocal.favoriteCurrencies)
    }

    @Test
    fun `UT-43 UserPreferences defaults to UYU, persists and sanitizes monthlySpendingLimit per scope, and resets cleanly`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val store = SharedPreferencesUserPreferencesStore(context)
            val scopeA = SharedPreferencesUserPreferencesStore.scopeKey("limit_user_a", isLocalTest = false)
            val scopeB = SharedPreferencesUserPreferencesStore.scopeKey("limit_user_b", isLocalTest = false)
            store.resetPreferences(scopeA)
            store.resetPreferences(scopeB)

            val initial = store.getPreferences(scopeA)
            assertEquals("UYU", initial.defaultCurrency)
            assertEquals(UserPreferences.DEFAULT_MONTHLY_SPENDING_LIMIT, initial.monthlySpendingLimit, 0.001)

            // Persist custom limit on scopeA
            store.setMonthlySpendingLimit(scopeA, 42_500.678)
            val persisted = SharedPreferencesUserPreferencesStore(context).getPreferences(scopeA)
            assertEquals(42_500.68, persisted.monthlySpendingLimit, 0.001)

            // ScopeB remains independent
            assertEquals(
                UserPreferences.DEFAULT_MONTHLY_SPENDING_LIMIT,
                store.getPreferences(scopeB).monthlySpendingLimit,
                0.001
            )

            // Negative / zero / NaN values fall back safely to default limit; excessive values clamp to max
            store.setMonthlySpendingLimit(scopeA, -100.0)
            assertEquals(
                UserPreferences.DEFAULT_MONTHLY_SPENDING_LIMIT,
                store.getPreferences(scopeA).monthlySpendingLimit,
                0.001
            )
            store.setMonthlySpendingLimit(scopeA, 99_999_999.0)
            assertEquals(
                UserPreferences.MAX_MONTHLY_SPENDING_LIMIT,
                store.getPreferences(scopeA).monthlySpendingLimit,
                0.001
            )

            // Reset restores default spending limit
            store.resetPreferences(scopeA)
            assertEquals(
                UserPreferences.DEFAULT_MONTHLY_SPENDING_LIMIT,
                store.getPreferences(scopeA).monthlySpendingLimit,
                0.001
            )
        }
}
