package com.example.data.repository

import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseDataSupportTest {

    private fun baseDraft(
        merchantName: String = "Ferreteria Central",
        totalAmount: Double = 12.50,
        taxAmount: Double = 2.00,
        subtotalAmount: Double = 10.50,
        currency: String = "USD",
        category: ExpenseCategory = ExpenseCategory.MATERIALS,
        receiptDate: String = "2026-11-28",
        projectTag: String = "Obra Norte",
        deductible: Boolean = true,
        notes: String = "Compra de prueba",
        lineItemsSummary: List<String> = listOf("Tornillos • USD 10.50"),
        source: ExpenseSource = ExpenseSource.MANUAL
    ) = ExpenseDraftInput(
        merchantName = merchantName,
        totalAmount = totalAmount,
        taxAmount = taxAmount,
        subtotalAmount = subtotalAmount,
        currency = currency,
        category = category,
        receiptDate = receiptDate,
        projectTag = projectTag,
        deductible = deductible,
        notes = notes,
        lineItemsSummary = lineItemsSummary,
        source = source
    )

    @Test
    fun `UT-01 rejects blank or whitespace merchant name`() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            ExpenseDataSupport.validateAndNormalize(baseDraft(merchantName = "   "))
        }
        assertEquals("Ingresa el nombre del comercio o proveedor.", error.message)
    }

    @Test
    fun `UT-02 parseDecimalAmount converts comma decimal 12,50 to 12_50`() {
        val parsed = ExpenseDataSupport.parseDecimalAmount("12,50")
        assertEquals(12.50, parsed!!, 0.0001)
        assertEquals(12.50, ExpenseDataSupport.parseDecimalAmount(" 12.50 ")!!, 0.0001)
        assertNull(ExpenseDataSupport.parseDecimalAmount("abc"))
    }

    @Test
    fun `UT-03 rounds amounts to 2 decimals and rejects out of range values`() {
        val normalized = ExpenseDataSupport.validateAndNormalize(
            baseDraft(
                totalAmount = 12.505,
                taxAmount = 2.004,
                subtotalAmount = 10.501
            )
        )
        assertEquals(12.51, normalized.totalAmount, 0.0001)
        assertEquals(2.00, normalized.taxAmount, 0.0001)
        assertEquals(10.50, normalized.subtotalAmount, 0.0001)

        assertThrows(IllegalArgumentException::class.java) {
            ExpenseDataSupport.validateAndNormalize(baseDraft(totalAmount = -0.01))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExpenseDataSupport.validateAndNormalize(baseDraft(totalAmount = 10_000_000.01))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExpenseDataSupport.validateAndNormalize(baseDraft(taxAmount = -1.0))
        }
    }

    @Test
    fun `UT-04 normalizes currency and enforces strict ISO calendar dates`() {
        val blankCurrency = ExpenseDataSupport.validateAndNormalize(baseDraft(currency = "   "))
        assertEquals("USD", blankCurrency.currency)

        val lowercaseCurrency = ExpenseDataSupport.validateAndNormalize(baseDraft(currency = " mxn "))
        assertEquals("MXN", lowercaseCurrency.currency)
        assertEquals("2026-11", lowercaseCurrency.monthKey)

        assertThrows(IllegalArgumentException::class.java) {
            ExpenseDataSupport.validateAndNormalize(baseDraft(currency = "ab"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExpenseDataSupport.validateAndNormalize(baseDraft(receiptDate = "28-11-2026"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExpenseDataSupport.validateAndNormalize(baseDraft(receiptDate = "2026-02-31"))
        }
        assertFalse(ExpenseDataSupport.isValidIsoDate("2026-13-01"))
        assertTrue(ExpenseDataSupport.isValidIsoDate("2024-02-29"))
        assertFalse(ExpenseDataSupport.isValidIsoDate("2025-02-29"))
    }

    @Test
    fun `UT-05 caps line items at 25, strips blanks, and truncates long text fields`() {
        val rawItems = (1..30).map { idx ->
            if (idx % 10 == 0) "   " else "Concepto $idx " + "x".repeat(140)
        }
        val normalized = ExpenseDataSupport.validateAndNormalize(
            baseDraft(
                merchantName = "M".repeat(150),
                projectTag = "P".repeat(90),
                notes = "N".repeat(600),
                lineItemsSummary = rawItems
            )
        )
        assertEquals(120, normalized.merchantName.length)
        assertEquals(60, normalized.projectTag!!.length)
        assertEquals(500, normalized.notes!!.length)
        assertEquals(25, normalized.lineItemsSummary.size)
        assertTrue(normalized.lineItemsSummary.all { it.length <= 120 && it.isNotBlank() })

        val blankOptional = ExpenseDataSupport.validateAndNormalize(
            baseDraft(projectTag = "   ", notes = "   ")
        )
        assertNull(blankOptional.projectTag)
        assertNull(blankOptional.notes)
    }
}
