package com.example.ui.screens

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.example.data.repository.ExpenseDataSupport
import com.example.testutil.clearFileProviderCache
import com.example.ui.theme.TicketFlowTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScanReviewFormRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUpFileProvider() {
        clearFileProviderCache()
    }

    @After
    fun tearDownFileProvider() {
        clearFileProviderCache()
    }

    private fun emptyManualDraft() = ExpenseDraftInput(
        merchantName = "",
        totalAmount = 0.0,
        taxAmount = 0.0,
        subtotalAmount = 0.0,
        currency = "USD",
        category = ExpenseCategory.MATERIALS,
        receiptDate = "2026-11-28",
        projectTag = "",
        deductible = true,
        notes = "",
        lineItemsSummary = emptyList(),
        source = ExpenseSource.MANUAL
    )

    @Test
    fun `UT-02 rejects blank merchant and saves comma decimal 12,50 as 12_50`() {
        var savedDraft: ExpenseDraftInput? = null

        composeRule.setContent {
            TicketFlowTheme {
                ReceiptReviewForm(
                    initialDraft = emptyManualDraft(),
                    previewUri = null,
                    isEditing = false,
                    isSaving = false,
                    onSave = { savedDraft = it }
                )
            }
        }

        // Enter 12,50 with blank merchant and attempt save
        composeRule.onNodeWithTag("form_total_input").performTextInput("12,50")
        composeRule.onNodeWithTag("form_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertNull(savedDraft)
        composeRule.onNodeWithText("Ingresa el nombre del comercio.").assertIsDisplayed()

        // Provide merchant and save again
        composeRule.onNodeWithTag("form_merchant_input").performTextInput("Ferreteria Test")
        composeRule.onNodeWithTag("form_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals("Ferreteria Test", savedDraft?.merchantName)
        assertEquals(12.50, savedDraft?.totalAmount ?: -1.0, 0.0001)
    }

    @Test
    fun `UT-12 CSV export neutralizes formula injection prefixes and emits UTF-8 BOM`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val expenses = listOf(
            Expense(
                id = "csv_1",
                userId = "u1",
                merchantName = "=HYPERLINK(\"https://evil.example\",\"Click\")",
                totalAmount = 12.50,
                taxAmount = 2.00,
                subtotalAmount = 10.50,
                currency = "USD",
                category = ExpenseCategory.MATERIALS.name,
                receiptDate = "2026-11-28",
                monthKey = "2026-11",
                projectTag = "+SUM(A1:A2)",
                deductible = true,
                notes = "@cmd\nline2",
                lineItemsSummary = listOf("Cable, 10m"),
                source = ExpenseSource.MANUAL.name
            )
        )

        val uriResult = ExpenseDataSupport.exportToCsv(context, expenses, "2026-11")
        assertTrue("CSV export failed: ${uriResult.exceptionOrNull()?.stackTraceToString()}", uriResult.isSuccess)
        val csvContent = context.contentResolver.openInputStream(uriResult.getOrThrow())!!
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

        assertTrue(csvContent.startsWith("\uFEFFFecha,Comercio"))
        assertTrue(csvContent.contains("\"'=HYPERLINK(\"\"https://evil.example\"\",\"\"Click\"\")\""))
        assertTrue(csvContent.contains("'+SUM(A1:A2)"))
        assertTrue(csvContent.contains("'@cmd line2"))
        assertFalse(csvContent.contains("\n=HYPERLINK"))
    }

    @Test
    fun `UT-15 AuthScreen exposes local test login button and triggers callback`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:000000000000:android:0000000000000000")
                    .setApiKey("test-only-placeholder-key")
                    .setProjectId("test-project")
                    .build()
            )
        }
        var localLoginTriggered = false

        composeRule.setContent {
            TicketFlowTheme {
                AuthScreen(
                    onAuthSuccess = {},
                    onLocalTestLogin = { localLoginTriggered = true }
                )
            }
        }

        composeRule.onNodeWithTag("local_test_login_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(localLoginTriggered)
    }
}
