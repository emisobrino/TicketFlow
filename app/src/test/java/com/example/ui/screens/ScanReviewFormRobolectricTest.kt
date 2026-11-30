package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.example.data.repository.ExpenseDataSupport
import com.example.testutil.clearFileProviderCache
import com.example.ui.theme.TicketFlowTheme
import com.example.ui.viewmodel.ScanUiState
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
        category = ExpenseCategory.TOOLS,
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
                category = ExpenseCategory.TOOLS.name,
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

    @Test
    fun `UT-29 PickingSource exposes PDF invoice option alongside camera, gallery, and manual entry`() {
        composeRule.setContent {
            TicketFlowTheme {
                ScanAndReviewSheet(
                    scanState = ScanUiState.PickingSource,
                    onDismiss = {},
                    onImageSelected = {},
                    onStartManual = {},
                    onSaveDraft = { _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("source_camera_button").assertExists()
        composeRule.onNodeWithTag("source_gallery_button").assertExists()
        composeRule.onNodeWithTag("source_pdf_button").assertExists()
        composeRule.onNodeWithTag("source_manual_button").assertExists()
        composeRule.onNodeWithText("Elegir factura PDF").assertExists()
    }

    @Test
    fun `UT-30 IVA field starts empty without 0_00 default and Back action hides keyboard before dismissing sheet`() {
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

        // IVA / Imp. does NOT prefill "0.00"; typing "21,50" enters cleanly without deleting a default
        composeRule.onNodeWithTag("form_merchant_input").performTextInput("Distribuidora Sur")
        composeRule.onNodeWithTag("form_total_input").performTextInput("121,50")
        composeRule.onNodeWithTag("form_tax_input").performTextInput("21,50")
        composeRule.onNodeWithTag("form_tax_input").assertTextContains("21,50")
        composeRule.onNodeWithTag("form_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(21.50, savedDraft?.taxAmount ?: -1.0, 0.0001)
        assertEquals(100.00, savedDraft?.subtotalAmount ?: -1.0, 0.0001)

        // Back behavior: if IME is visible, hide keyboard ONLY and keep sheet open; when IME is hidden, dismiss sheet
        var hideKeyboardCount = 0
        var dismissCount = 0
        resolveSheetBackAction(
            isImeVisible = true,
            isSaving = false,
            onHideKeyboard = { hideKeyboardCount++ },
            onDismissSheet = { dismissCount++ }
        )
        assertEquals(1, hideKeyboardCount)
        assertEquals(0, dismissCount)

        resolveSheetBackAction(
            isImeVisible = false,
            isSaving = false,
            onHideKeyboard = { hideKeyboardCount++ },
            onDismissSheet = { dismissCount++ }
        )
        assertEquals(1, hideKeyboardCount)
        assertEquals(1, dismissCount)
    }

    @Test
    fun `UT-46 ReceiptReviewForm validates ISO date, adds and removes line items, switches category hints, and toggles deductible`() {
        var savedDraft: ExpenseDraftInput? = null

        composeRule.setContent {
            TicketFlowTheme {
                ReceiptReviewForm(
                    initialDraft = emptyManualDraft().copy(
                        merchantName = "Antel",
                        totalAmount = 1200.0,
                        currency = "UYU",
                        lineItemsSummary = listOf("Plan Fibra • 1200")
                    ),
                    previewUri = null,
                    isEditing = false,
                    isSaving = false,
                    onSave = { savedDraft = it }
                )
            }
        }

        // Invalid date format triggers validation error and prevents save
        composeRule.onNodeWithTag("form_date_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("form_date_input").performTextInput("28-11-2026")
        composeRule.onNodeWithTag("form_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertNull(savedDraft)
        composeRule.onNodeWithText("La fecha debe seguir el formato AAAA-MM-DD.").assertIsDisplayed()

        // Fix ISO date
        composeRule.onNodeWithTag("form_date_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("form_date_input").performTextInput("2026-11-29")

        // Select SERVICES category -> displays UTE/Antel examples hint
        composeRule.onNodeWithTag("form_category_SERVICES").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("form_category_hint").assertTextContains("UTE", substring = true)

        // Remove existing line item and add a new concept
        composeRule.onNodeWithContentDescription("Quitar concepto").performScrollTo().performClick()
        composeRule.onNodeWithText("Agregar concepto (ej. Cable 10m • $15)").performScrollTo()
            .performTextInput("Router Wi-Fi")
        composeRule.onNodeWithContentDescription("Agregar concepto").performScrollTo().performClick()

        // Toggle deductible switch off and add notes
        composeRule.onNodeWithTag("form_deductible_switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("form_notes_input").performScrollTo().performTextInput("Uso oficina")

        // Save and assert normalized fields
        composeRule.onNodeWithTag("form_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals("Antel", savedDraft?.merchantName)
        assertEquals("2026-11-29", savedDraft?.receiptDate)
        assertEquals(ExpenseCategory.SERVICES, savedDraft?.category)
        assertFalse(savedDraft?.deductible ?: true)
        assertEquals(listOf("Router Wi-Fi"), savedDraft?.lineItemsSummary)
        assertEquals("Uso oficina", savedDraft?.notes)
    }

    @Test
    fun `UT-47 ScanAndReviewSheet handles Analyzing, Error fallback & retry, and Saving back-lock states`() {
        val sampleUri = Uri.parse("content://test/receipt.jpg")
        val state = androidx.compose.runtime.mutableStateOf<ScanUiState>(ScanUiState.Analyzing(sampleUri))
        var manualStarted = false
        var retriedUri: Uri? = null

        composeRule.setContent {
            TicketFlowTheme {
                ScanAndReviewSheet(
                    scanState = state.value,
                    onDismiss = {},
                    onImageSelected = { retriedUri = it },
                    onStartManual = { manualStarted = true },
                    onSaveDraft = { _, _, _ -> }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Analizando recibo con IA...").assertIsDisplayed()

        // Switch to Error state with retry + manual fallback
        state.value = ScanUiState.Error(message = "Fallo al leer imagen", previewUri = sampleUri)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No se pudo completar el análisis").assertIsDisplayed()
        composeRule.onNodeWithText("Fallo al leer imagen").assertIsDisplayed()
        composeRule.onNodeWithText("Reintentar").performClick()
        composeRule.waitForIdle()
        assertEquals(sampleUri, retriedUri)

        composeRule.onNodeWithText("Carga manual").performClick()
        composeRule.waitForIdle()
        assertTrue(manualStarted)

        // Switch to Saving state -> back action must not dismiss sheet while saving
        state.value = ScanUiState.Saving(sampleUri)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Guardando en la nube...").assertIsDisplayed()

        var dismissWhileSaving = 0
        resolveSheetBackAction(
            isImeVisible = false,
            isSaving = true,
            onHideKeyboard = {},
            onDismissSheet = { dismissWhileSaving++ }
        )
        assertEquals(0, dismissWhileSaving)
    }
}
