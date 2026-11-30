package com.example.ui.components

import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseSource
import com.example.data.model.SyncStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattingUtilsAndModelTest {

    @Test
    fun `UT-13 enum parsers normalize case and fall back safely`() {
        assertEquals(ExpenseCategory.TOOLS, ExpenseCategory.fromRaw("tools"))
        assertEquals(ExpenseCategory.OTHER, ExpenseCategory.fromRaw("MATERIALS"))
        assertEquals(ExpenseCategory.OTHER, ExpenseCategory.fromRaw("invalid"))
        assertEquals(ExpenseCategory.OTHER, ExpenseCategory.fromRaw(null))

        assertEquals(ExpenseSource.AI_SCAN, ExpenseSource.fromRaw("ai_scan"))
        assertEquals(ExpenseSource.MANUAL, ExpenseSource.fromRaw("unknown"))

        assertEquals(SyncStatus.PENDING_CREATE, SyncStatus.fromRaw("pending_create"))
        assertEquals(SyncStatus.SYNCED, SyncStatus.fromRaw("   "))
    }

    @Test
    fun `UT-13 formatting utilities handle ALL month key, valid dates, and invalid currency fallback`() {
        assertEquals("Todo el historial", formatMonthLabel("ALL"))
        val formattedDate = formatReadableDate("2026-11-28")
        assertTrue(formattedDate.contains("2026") && formattedDate.contains("28"))
        assertEquals("not-a-date", formatReadableDate("not-a-date"))

        val fallbackCurrency = formatCurrency(12.5, "INVALID")
        assertEquals("INVALID 12.50", fallbackCurrency)
    }

    @Test
    fun `UT-31 new expense categories and UTE Antel service aliases parse accurately`() {
        assertEquals(11, ExpenseCategory.entries.size)
        assertTrue(ExpenseCategory.SERVICES.examplesEs?.contains("UTE") == true)
        assertTrue(ExpenseCategory.SERVICES.examplesEs?.contains("Antel") == true)

        assertEquals(ExpenseCategory.SERVICES, ExpenseCategory.fromRaw("UTE"))
        assertEquals(ExpenseCategory.SERVICES, ExpenseCategory.fromRaw("Antel"))
        assertEquals(ExpenseCategory.RENT, ExpenseCategory.fromRaw("Alquiler"))
        assertEquals(ExpenseCategory.COMMON_EXPENSES, ExpenseCategory.fromRaw("Gastos comunes"))
        assertEquals(ExpenseCategory.CLOTHING, ExpenseCategory.fromRaw("Ropa"))
        assertEquals(ExpenseCategory.TECHNOLOGY, ExpenseCategory.fromRaw("Tecnología"))
        assertEquals(ExpenseCategory.CARD_PAYMENT, ExpenseCategory.fromRaw("Pago de tarjetas"))
        assertEquals(ExpenseCategory.RENT, ExpenseCategory.fromRaw("RENT"))
        assertEquals(ExpenseCategory.CARD_PAYMENT, ExpenseCategory.fromRaw("CARD_PAYMENT"))
    }
}
