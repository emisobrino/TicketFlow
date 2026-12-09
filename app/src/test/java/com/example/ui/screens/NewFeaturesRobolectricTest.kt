package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.example.data.preferences.InMemoryUserPreferencesStore
import com.example.data.preferences.UserPreferences
import com.example.data.repository.ReceiptAiRepository
import com.example.testutil.FakeExpenseStore
import com.example.testutil.clearFileProviderCache
import com.example.ui.components.ExpenseDetailContent
import com.example.ui.components.ExpenseFiltersBottomSheet
import com.example.ui.theme.TicketFlowTheme
import com.example.ui.viewmodel.ExpenseFilters
import com.example.ui.viewmodel.ExpensesUiState
import com.example.ui.viewmodel.ExpensesViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NewFeaturesRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        clearFileProviderCache()
        context = ApplicationProvider.getApplicationContext()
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
    }

    @After
    fun tearDown() {
        clearFileProviderCache()
    }

    private fun parseDate(iso: String) =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)!!

    @Test
    fun `UT-59 Dashboard displays recurring reminders and 1-tap registration logs current month bill`() {
        val store = FakeExpenseStore()
        val janRent = Expense(
            id = "rent_jan",
            userId = "user_a",
            merchantName = "Alquiler Edificio",
            totalAmount = 21000.0,
            taxAmount = 0.0,
            subtotalAmount = 21000.0,
            currency = "UYU",
            category = ExpenseCategory.RENT.name,
            receiptDate = "2026-01-05",
            monthKey = "2026-01",
            deductible = false,
            source = ExpenseSource.MANUAL.name,
            recurring = true,
            dueDayOfMonth = 5
        )
        store.setExpenses(listOf(janRent))

        val viewModel = ExpensesViewModel(
            repository = store,
            aiRepository = ReceiptAiRepository(),
            currentUserId = "user_a",
            preferencesStore = InMemoryUserPreferencesStore(),
            currentDateProvider = { parseDate("2026-02-10") }
        )

        composeRule.setContent {
            TicketFlowTheme {
                val data by viewModel.viewData.collectAsStateWithLifecycle()
                DashboardScreen(
                    data = data,
                    onSelectMonth = viewModel::setMonthFilter,
                    onToggleCategory = viewModel::toggleCategoryFilter,
                    onExpenseClick = {},
                    onScanClick = {},
                    onViewAllExpenses = {},
                    onQuickRegisterRecurring = viewModel::quickRegisterRecurringReminder,
                    onEditRecurring = viewModel::openRecurringReminderInForm
                )
            }
        }

        composeRule.waitUntil(3000L) {
            composeRule.onAllNodesWithTag("dashboard_list").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("dashboard_list").performScrollToNode(hasTestTag("recurring_reminders_card"))
        composeRule.onNodeWithTag("recurring_register_rent_jan").performScrollTo().performClick()
        composeRule.waitForIdle()

        val allExpenses = (viewModel.viewData.value.uiState as ExpensesUiState.Success).expenses
        assertEquals(2, allExpenses.size)
        assertTrue(allExpenses.any { it.monthKey == "2026-02" && it.merchantName == "Alquiler Edificio" && it.recurring })
        composeRule.onNodeWithTag("dashboard_list").performScrollToNode(hasTestTag("recurring_reminders_card"))
        composeRule.onNodeWithText("Al día").assertIsDisplayed()
    }

    @Test
    fun `UT-60 Dashboard monthly trends card compares months, toggles currencies, and selects trend bars`() {
        val store = FakeExpenseStore()
        store.setExpenses(
            listOf(
                Expense(
                    id = "oct_1",
                    userId = "user_a",
                    merchantName = "Antel",
                    totalAmount = 1000.0,
                    taxAmount = 180.0,
                    subtotalAmount = 820.0,
                    currency = "UYU",
                    category = ExpenseCategory.SERVICES.name,
                    receiptDate = "2026-10-10",
                    monthKey = "2026-10",
                    source = ExpenseSource.MANUAL.name
                ),
                Expense(
                    id = "nov_1",
                    userId = "user_a",
                    merchantName = "Antel",
                    totalAmount = 1500.0,
                    taxAmount = 270.0,
                    subtotalAmount = 1230.0,
                    currency = "UYU",
                    category = ExpenseCategory.SERVICES.name,
                    receiptDate = "2026-11-10",
                    monthKey = "2026-11",
                    source = ExpenseSource.MANUAL.name
                ),
                Expense(
                    id = "nov_usd",
                    userId = "user_a",
                    merchantName = "GitHub",
                    totalAmount = 20.0,
                    taxAmount = 0.0,
                    subtotalAmount = 20.0,
                    currency = "USD",
                    category = ExpenseCategory.TECHNOLOGY.name,
                    receiptDate = "2026-11-12",
                    monthKey = "2026-11",
                    source = ExpenseSource.MANUAL.name
                )
            )
        )

        val viewModel = ExpensesViewModel(
            repository = store,
            aiRepository = ReceiptAiRepository(),
            currentUserId = "user_a",
            preferencesStore = InMemoryUserPreferencesStore(),
            currentDateProvider = { parseDate("2026-11-20") }
        )

        composeRule.setContent {
            TicketFlowTheme {
                val data by viewModel.viewData.collectAsStateWithLifecycle()
                DashboardScreen(
                    data = data,
                    onSelectMonth = viewModel::setMonthFilter,
                    onToggleCategory = viewModel::toggleCategoryFilter,
                    onExpenseClick = {},
                    onScanClick = {},
                    onViewAllExpenses = {}
                )
            }
        }

        composeRule.waitUntil(3000L) {
            composeRule.onAllNodesWithTag("dashboard_list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("dashboard_list").performScrollToNode(hasTestTag("monthly_trends_card"))
        composeRule.onNodeWithTag("trends_delta_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("trends_top_category_delta").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("trend_month_button_2026-10").performScrollTo().performClick()
        composeRule.onNodeWithTag("trends_selected_month_pill").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("trends_currency_chip_USD").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `UT-61 Detail opens attachment viewer with image and shows missing state for broken URI`() {
        val tempFile = File(context.cacheDir, "viewer_test.png").apply {
            val bitmap = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888)
            outputStream().use { out ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
        }
        val validExpense = Expense(
            id = "att_1",
            userId = "user_a",
            merchantName = "Tienda Inglesa",
            totalAmount = 850.0,
            taxAmount = 150.0,
            subtotalAmount = 700.0,
            currency = "UYU",
            category = ExpenseCategory.MEALS.name,
            receiptDate = "2026-11-15",
            monthKey = "2026-11",
            source = ExpenseSource.AI_SCAN.name,
            attachmentUri = Uri.fromFile(tempFile).toString(),
            attachmentMimeType = "image/png"
        )

        composeRule.setContent {
            TicketFlowTheme {
                ExpenseDetailContent(
                    expense = validExpense,
                    onEdit = {},
                    onDelete = {}
                )
            }
        }

        composeRule.onNodeWithTag("detail_view_attachment_button").performScrollTo().performClick()
        composeRule.waitUntil(3000L) {
            composeRule.onAllNodesWithTag("attachment_viewer_dialog").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(3000L) {
            composeRule.onAllNodesWithTag("attachment_viewer_image").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("attachment_viewer_missing_state").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("attachment_viewer_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("attachment_viewer_image").assertIsDisplayed()
        composeRule.onNodeWithTag("attachment_viewer_zoom_in").performClick()
        composeRule.onNodeWithTag("attachment_viewer_close_button").performClick()
        composeRule.waitForIdle()

        tempFile.delete()
        composeRule.onNodeWithTag("detail_view_attachment_button").performScrollTo().performClick()
        composeRule.waitUntil(3000L) {
            composeRule.onAllNodesWithTag("attachment_viewer_missing_state").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("attachment_viewer_missing_state").assertIsDisplayed()
    }

    @Test
    fun `UT-62 Duplicate detection prompts before saving and respects review or confirm actions`() {
        val store = FakeExpenseStore()
        store.setExpenses(
            listOf(
                Expense(
                    id = "dup_1",
                    userId = "user_a",
                    merchantName = "Estación ANCAP",
                    totalAmount = 1800.0,
                    taxAmount = 0.0,
                    subtotalAmount = 1800.0,
                    currency = "UYU",
                    category = ExpenseCategory.FUEL.name,
                    receiptDate = "2026-11-18",
                    monthKey = "2026-11",
                    source = ExpenseSource.MANUAL.name
                )
            )
        )
        val viewModel = ExpensesViewModel(
            repository = store,
            aiRepository = ReceiptAiRepository(),
            currentUserId = "user_a",
            preferencesStore = InMemoryUserPreferencesStore(),
            currentDateProvider = { parseDate("2026-11-18") }
        )

        val duplicateDraft = ExpenseDraftInput(
            merchantName = "Estacion ANCAP",
            totalAmount = 1800.0,
            taxAmount = 0.0,
            subtotalAmount = 1800.0,
            currency = "UYU",
            category = ExpenseCategory.FUEL,
            receiptDate = "2026-11-18",
            projectTag = "",
            deductible = true,
            notes = "",
            lineItemsSummary = emptyList(),
            source = ExpenseSource.MANUAL,
            recurring = false
        )

        composeRule.setContent {
            TicketFlowTheme {
                val viewData by viewModel.viewData.collectAsStateWithLifecycle()
                val scanState by viewModel.scanState.collectAsStateWithLifecycle()
                val duplicatePrompt by viewModel.pendingDuplicatePrompt.collectAsStateWithLifecycle()
                check(viewData.currentMonthKey.isNotEmpty())
                ScanAndReviewSheet(
                    scanState = scanState,
                    duplicatePrompt = duplicatePrompt,
                    onDismiss = viewModel::dismissScanSheet,
                    onImageSelected = {},
                    onStartManual = viewModel::startManualDraft,
                    onSaveDraft = { d, id, uri -> viewModel.saveExpense(d, id, uri) },
                    onConfirmDuplicateSave = viewModel::confirmSaveDespiteDuplicate,
                    onDismissDuplicatePrompt = viewModel::dismissDuplicatePrompt
                )
            }
        }

        composeRule.waitUntil(3000L) {
            viewModel.viewData.value.uiState is ExpensesUiState.Success
        }
        viewModel.saveExpense(duplicateDraft, editingExpenseId = null, previewUri = null)
        composeRule.waitUntil(3000L) {
            composeRule.onAllNodesWithTag("duplicate_warning_dialog").fetchSemanticsNodes().isNotEmpty()
        }

        // Cancel save via "Revisar datos"
        composeRule.onNodeWithTag("duplicate_dialog_review_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0, store.addedDrafts.size)

        // Trigger again and confirm "Guardar de todas formas"
        viewModel.saveExpense(duplicateDraft, editingExpenseId = null, previewUri = null)
        composeRule.waitUntil(3000L) {
            composeRule.onAllNodesWithTag("duplicate_warning_dialog").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("duplicate_dialog_confirm_button").performClick()
        composeRule.waitUntil(3000L) {
            store.addedDrafts.size == 1
        }
        assertEquals(1, store.addedDrafts.size)
    }

    @Test
    fun `UT-71 Settings currency favorite star with quick chips and MATERIALS category removal guard`() {
        // Guard: MATERIALS was removed from ExpenseCategory while legacy raw values map safely to OTHER
        assertFalse(ExpenseCategory.entries.any { it.name == "MATERIALS" || it.labelEs.equals("Materiales", ignoreCase = true) })
        assertEquals(ExpenseCategory.OTHER, ExpenseCategory.fromRaw("MATERIALS"))
        assertEquals(ExpenseCategory.OTHER, ExpenseCategory.fromRaw("Materiales"))

        var prefsState by mutableStateOf(UserPreferences())
        var stage by mutableStateOf(0)

        val sampleDraft = ExpenseDraftInput(
            merchantName = "Ferretería",
            totalAmount = 500.0,
            taxAmount = 90.0,
            subtotalAmount = 410.0,
            currency = "UYU",
            category = ExpenseCategory.TOOLS,
            receiptDate = "2026-11-20",
            projectTag = "",
            deductible = true,
            notes = "",
            lineItemsSummary = emptyList(),
            source = ExpenseSource.MANUAL
        )

        composeRule.setContent {
            TicketFlowTheme {
                Box(modifier = Modifier.width(400.dp).height(800.dp)) {
                    when (stage) {
                        0 -> SettingsScreen(
                            sessionLabel = "Prueba Local",
                            isLocalTest = true,
                            preferences = prefsState,
                            onSelectDefaultCurrency = { code ->
                                prefsState = prefsState.copy(defaultCurrency = code)
                            },
                            onToggleFavoriteCurrency = { code ->
                                val updated = if (code in prefsState.favoriteCurrencies) {
                                    prefsState.favoriteCurrencies - code
                                } else {
                                    prefsState.favoriteCurrencies + code
                                }
                                prefsState = prefsState.copy(favoriteCurrencies = updated)
                            },
                            onSelectExportFormat = { fmt ->
                                prefsState = prefsState.copy(preferredExportFormat = fmt)
                            },
                            onResetPreferences = { prefsState = UserPreferences() },
                            onBack = {}
                        )
                        1 -> Column(modifier = Modifier.fillMaxSize()) {
                            Box(modifier = Modifier.weight(1f)) {
                                ReceiptReviewForm(
                                    initialDraft = sampleDraft,
                                    previewUri = null,
                                    isEditing = false,
                                    isSaving = false,
                                    onSave = {}
                                )
                            }
                        }
                        else -> ExpenseFiltersBottomSheet(
                            filters = ExpenseFilters(),
                            availableMonths = listOf("2026-11"),
                            availableCurrencies = listOf("UYU", "USD"),
                            onSelectMonth = {},
                            onToggleCategory = {},
                            onClearCategories = {},
                            onSelectDeductible = {},
                            onSelectCurrency = {},
                            onSelectSource = {},
                            onSelectSortOrder = {},
                            onClearAll = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }

        // Stage 0: Currency card pre-populated default + favorite star + quick favorite chip selection
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_currency_card"))
        composeRule.onNodeWithTag("settings_currency_dropdown").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("UYU — Peso uruguayo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_default_currency_star").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue("UYU" in prefsState.favoriteCurrencies)
        composeRule.onNodeWithText("Favoritas rápidas").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_quick_fav_UYU").performScrollTo().assertIsDisplayed()

        // Change default via dropdown to EUR, then tap quick favorite UYU chip to switch back
        composeRule.onNodeWithTag("settings_currency_dropdown").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_currency_EUR").performClick()
        composeRule.waitForIdle()
        assertEquals("EUR", prefsState.defaultCurrency)

        composeRule.onNodeWithTag("settings_quick_fav_UYU").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("UYU", prefsState.defaultCurrency)

        // Stage 1: ReceiptReviewForm category selector has no Materiales chip
        stage = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("form_category_TOOLS").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("form_category_MATERIALS").assertDoesNotExist()
        composeRule.onNodeWithText("Materiales").assertDoesNotExist()

        // Stage 2: ExpenseFiltersBottomSheet category list has no Materiales chip
        stage = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sheet_category_TOOLS").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sheet_category_MATERIALS").assertDoesNotExist()
        composeRule.onNodeWithText("Materiales").assertDoesNotExist()
    }
}
