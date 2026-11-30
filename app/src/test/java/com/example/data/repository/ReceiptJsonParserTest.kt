package com.example.data.repository

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseSource
import java.io.File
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
class ReceiptJsonParserTest {

    @Test
    fun `UT-06 parses valid AI JSON payload into normalized ExpenseDraftInput`() {
        val json = """
            {
              "merchantName": "Ferreteria El Tornillo",
              "receiptDate": "2026-11-28",
              "currency": "mxn",
              "subtotalAmount": 100.00,
              "taxAmount": 16.00,
              "totalAmount": 116.00,
              "category": "TOOLS",
              "deductible": true,
              "lineItems": [
                {"description": "Taladro percutor", "amount": 100.0}
              ],
              "confidenceNote": "Lectura clara del comprobante."
            }
        """.trimIndent()

        val result = ReceiptJsonParser.parse(json, fallbackDate = "2026-11-27")
        assertTrue(result.isSuccess)
        val draft = result.getOrThrow()
        assertEquals("Ferreteria El Tornillo", draft.merchantName)
        assertEquals("2026-11-28", draft.receiptDate)
        assertEquals("MXN", draft.currency)
        assertEquals(116.00, draft.totalAmount, 0.001)
        assertEquals(16.00, draft.taxAmount, 0.001)
        assertEquals(100.00, draft.subtotalAmount, 0.001)
        assertEquals(ExpenseCategory.TOOLS, draft.category)
        assertTrue(draft.deductible)
        assertEquals(ExpenseSource.AI_SCAN, draft.source)
        assertEquals(listOf("Taladro percutor • MXN 100.00"), draft.lineItemsSummary)
        assertEquals("Lectura clara del comprobante.", draft.confidenceNote)
    }

    @Test
    fun `UT-06 defensive fallbacks handle malformed dates, unknown categories, negative amounts, and 30 items`() {
        val itemsJson = (1..30).joinToString(",") { idx ->
            """{"description":"Item $idx","amount":${if (idx == 1) -5.0 else 2.5}}"""
        }
        val longNote = "A".repeat(450)
        val json = """
            {
              "merchantName": "   ",
              "receiptDate": "2026-02-31",
              "currency": "$1",
              "subtotalAmount": 0.0,
              "taxAmount": -4.0,
              "totalAmount": 25.0,
              "category": "CRYPTO_GAMING",
              "deductible": false,
              "lineItems": [$itemsJson],
              "confidenceNote": "$longNote"
            }
        """.trimIndent()

        val draft = ReceiptJsonParser.parse(json, fallbackDate = "2026-11-28").getOrThrow()
        assertEquals("Comercio detectado", draft.merchantName)
        assertEquals("2026-11-28", draft.receiptDate)
        assertEquals("UYU", draft.currency)
        assertEquals(0.0, draft.taxAmount, 0.001)
        assertEquals(25.0, draft.totalAmount, 0.001)
        assertEquals(25.0, draft.subtotalAmount, 0.001)
        assertEquals(ExpenseCategory.OTHER, draft.category)
        assertFalse(draft.deductible)
        assertEquals(25, draft.lineItemsSummary.size)
        assertEquals("Item 1 • UYU 0.00", draft.lineItemsSummary.first())
        assertEquals(300, draft.confidenceNote?.length)
    }

    @Test
    fun `DEF-17 malformed or truncated JSON returns Result failure instead of throwing`() {
        val result = ReceiptJsonParser.parse("{not-valid-json", fallbackDate = "2026-11-28")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)

        val emptyNoteJson = """{"merchantName":"Tienda","receiptDate":"2026-11-28","totalAmount":10.0,"confidenceNote":"   "}"""
        val draft = ReceiptJsonParser.parse(emptyNoteJson, fallbackDate = "2026-11-28").getOrThrow()
        assertNull(draft.confidenceNote)
    }

    @Test
    fun `UT-18 preserves valid ISO 4217 currency detected by AI and rejects non-ISO codes`() {
        val validOutsideCatalog = """{"merchantName":"Cafe Montreal","receiptDate":"2026-11-28","currency":"cad","totalAmount":18.5}"""
        val draftCad = ReceiptJsonParser.parse(validOutsideCatalog, fallbackDate = "2026-11-28").getOrThrow()
        assertEquals("CAD", draftCad.currency)

        val validCatalog = """{"merchantName":"Super UY","receiptDate":"2026-11-28","currency":"uyu","totalAmount":500.0}"""
        val draftUyu = ReceiptJsonParser.parse(validCatalog, fallbackDate = "2026-11-28").getOrThrow()
        assertEquals("UYU", draftUyu.currency)

        val nonIso = """{"merchantName":"Tienda","receiptDate":"2026-11-28","currency":"PESOS","totalAmount":50.0}"""
        val draftFallback = ReceiptJsonParser.parse(nonIso, fallbackDate = "2026-11-28").getOrThrow()
        assertEquals("UYU", draftFallback.currency)
    }

    @Test
    fun `UT-28 ReceiptAiRepository detects PDF by extension or magic header and enforces size limit`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "pdf_test").apply { mkdirs() }

        val magicPdfNoExt = File(cacheDir, "document_blob")
        magicPdfNoExt.writeBytes("%PDF-1.4\n%fake-invoice".toByteArray(Charsets.UTF_8))
        val magicUri = Uri.fromFile(magicPdfNoExt)
        assertTrue(ReceiptAiRepository.isPdfUri(context, magicUri))

        val readOk = ReceiptAiRepository.readPdfBytesLimited(context, magicUri, maxBytes = 1024)
        assertTrue(readOk.isSuccess)

        val readTooLarge = ReceiptAiRepository.readPdfBytesLimited(context, magicUri, maxBytes = 5)
        assertTrue(readTooLarge.isFailure)

        val jpgFile = File(cacheDir, "photo.jpg")
        jpgFile.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()))
        assertFalse(ReceiptAiRepository.isPdfUri(context, Uri.fromFile(jpgFile)))
    }

    @Test
    fun `UT-32 parses new expense categories including RENT, COMMON_EXPENSES, CLOTHING, TECHNOLOGY, CARD_PAYMENT`() {
        val cases = listOf(
            "RENT" to ExpenseCategory.RENT,
            "COMMON_EXPENSES" to ExpenseCategory.COMMON_EXPENSES,
            "CLOTHING" to ExpenseCategory.CLOTHING,
            "TECHNOLOGY" to ExpenseCategory.TECHNOLOGY,
            "CARD_PAYMENT" to ExpenseCategory.CARD_PAYMENT,
            "SERVICES" to ExpenseCategory.SERVICES
        )
        cases.forEach { (raw, expected) ->
            val json = """
                {
                  "merchantName": "Comercio $raw",
                  "receiptDate": "2026-11-28",
                  "currency": "UYU",
                  "totalAmount": 1500.0,
                  "category": "$raw",
                  "deductible": false
                }
            """.trimIndent()
            val draft = ReceiptJsonParser.parse(json, fallbackDate = "2026-11-28").getOrThrow()
            assertEquals(expected, draft.category)
        }
    }
}
