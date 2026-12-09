package com.example.core

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseSource
import com.example.data.model.ExportFormat
import com.example.data.model.RecurringBillReminder
import com.example.data.model.RecurringReminderStatus
import com.example.data.preferences.InMemoryUserPreferencesStore
import com.example.data.preferences.NotificationSettings
import com.example.data.preferences.SharedPreferencesUserPreferencesStore
import com.example.data.preferences.UserPreferences
import com.example.data.repository.ReceiptAiRepository
import com.example.testutil.FakeExpenseStore
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.TicketFlowTheme
import com.example.ui.viewmodel.ExpensesUiState
import com.example.ui.viewmodel.ExpensesViewModel
import com.example.ui.viewmodel.MonthlySpendingLimitStatus
import com.example.ui.viewmodel.ScanUiState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotificationSettingsAndDispatcherTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleReminder(
        id: String,
        merchant: String,
        daysUntilDue: Int,
        status: RecurringReminderStatus
    ): RecurringBillReminder {
        val expense = Expense(
            id = id,
            userId = "user_a",
            merchantName = merchant,
            totalAmount = 1200.0,
            taxAmount = 0.0,
            subtotalAmount = 1200.0,
            currency = "UYU",
            category = ExpenseCategory.SERVICES.name,
            receiptDate = "2026-10-10",
            monthKey = "2026-10",
            source = ExpenseSource.MANUAL.name,
            recurring = true,
            dueDayOfMonth = 10
        )
        return RecurringBillReminder(
            templateExpense = expense,
            merchantName = merchant,
            category = ExpenseCategory.SERVICES,
            currency = "UYU",
            estimatedAmount = 1200.0,
            taxAmount = 0.0,
            subtotalAmount = 1200.0,
            dueDayOfMonth = 10,
            effectiveDueDayThisMonth = 10,
            dueDateIsoThisMonth = "2026-11-10",
            daysUntilDue = daysUntilDue,
            status = status
        )
    }

    @Test
    fun `UT-63 NotificationSettings persist per scope, sanitize bounds, and reset to defaults`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SharedPreferencesUserPreferencesStore(context)
        val scopeA = SharedPreferencesUserPreferencesStore.scopeKey("notif_user_a", isLocalTest = false)
        val scopeB = SharedPreferencesUserPreferencesStore.scopeKey("notif_user_b", isLocalTest = false)
        store.resetPreferences(scopeA)
        store.resetPreferences(scopeB)

        store.updateNotificationSettings(scopeA) {
            it.copy(
                notificationsEnabled = false,
                dueRemindersEnabled = false,
                dueReminderDaysBefore = 99,
                budgetAlertsEnabled = true,
                budgetAlertThresholdPercent = 10
            )
        }

        val reloadedA = SharedPreferencesUserPreferencesStore(context).getPreferences(scopeA).notificationSettings
        assertFalse(reloadedA.notificationsEnabled)
        assertFalse(reloadedA.dueRemindersEnabled)
        assertEquals(7, reloadedA.dueReminderDaysBefore)
        assertTrue(reloadedA.budgetAlertsEnabled)
        assertEquals(50, reloadedA.budgetAlertThresholdPercent)

        val untouchedB = store.getPreferences(scopeB).notificationSettings
        assertTrue(untouchedB.notificationsEnabled)
        assertTrue(untouchedB.dueRemindersEnabled)
        assertEquals(NotificationSettings.DEFAULT_DUE_REMINDER_DAYS_BEFORE, untouchedB.dueReminderDaysBefore)
        assertEquals(NotificationSettings.DEFAULT_BUDGET_ALERT_THRESHOLD_PERCENT, untouchedB.budgetAlertThresholdPercent)

        store.resetPreferences(scopeA)
        assertEquals(NotificationSettings(), store.getPreferences(scopeA).notificationSettings)
    }

    @Test
    fun `UT-64 NotificationDecisionEngine and AndroidNotificationDispatcher respect settings, thresholds, and dedup`() {
        val overdue = sampleReminder("r1", "Alquiler", -2, RecurringReminderStatus.OVERDUE)
        val dueSoon = sampleReminder("r2", "Antel", 2, RecurringReminderStatus.DUE_SOON)
        val upcomingFar = sampleReminder("r3", "UTE", 6, RecurringReminderStatus.UPCOMING)
        val alreadyPaid = sampleReminder("r4", "Gastos Comunes", 0, RecurringReminderStatus.REGISTERED_THIS_MONTH)
        val allReminders = listOf(overdue, dueSoon, upcomingFar, alreadyPaid)

        // Master disabled blocks all
        assertTrue(
            NotificationDecisionEngine.selectDueRemindersToNotify(
                NotificationSettings(notificationsEnabled = false),
                allReminders
            ).isEmpty()
        )
        assertEquals(
            BudgetAlertTier.NONE,
            NotificationDecisionEngine.evaluateBudgetAlertTier(
                NotificationSettings(notificationsEnabled = false),
                MonthlySpendingLimitStatus(monthKey = "2026-11", spentAmount = 26_000.0, limitAmount = 25_000.0)
            )
        )

        // 1-day window selects OVERDUE only (not 2 days out or REGISTERED_THIS_MONTH)
        val oneDaySelected = NotificationDecisionEngine.selectDueRemindersToNotify(
            NotificationSettings(dueReminderDaysBefore = 1),
            allReminders
        )
        assertEquals(listOf("r1"), oneDaySelected.map { it.templateExpense.id })

        // 7-day window selects OVERDUE, DUE_SOON, and UPCOMING 6d (still excludes paid)
        val sevenDaySelected = NotificationDecisionEngine.selectDueRemindersToNotify(
            NotificationSettings(dueReminderDaysBefore = 7),
            allReminders
        )
        assertEquals(listOf("r1", "r2", "r3"), sevenDaySelected.map { it.templateExpense.id })

        // Budget threshold evaluation
        val statusAt80 = MonthlySpendingLimitStatus(
            monthKey = "2026-11",
            spentAmount = 20_000.0,
            limitAmount = 25_000.0
        )
        assertEquals(
            BudgetAlertTier.THRESHOLD_REACHED,
            NotificationDecisionEngine.evaluateBudgetAlertTier(
                NotificationSettings(budgetAlertThresholdPercent = 80),
                statusAt80
            )
        )
        assertEquals(
            BudgetAlertTier.NONE,
            NotificationDecisionEngine.evaluateBudgetAlertTier(
                NotificationSettings(budgetAlertThresholdPercent = 90),
                statusAt80
            )
        )
        assertEquals(
            BudgetAlertTier.EXCEEDED,
            NotificationDecisionEngine.evaluateBudgetAlertTier(
                NotificationSettings(budgetAlertThresholdPercent = 90),
                statusAt80.copy(spentAmount = 26_000.0)
            )
        )

        // Real Robolectric AndroidNotificationDispatcher posts and deduplicates
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.cancelAll()
        val shadowNotificationManager = shadowOf(manager)

        val dispatcher = AndroidNotificationDispatcher(app)
        dispatcher.evaluateAndDispatch(
            scopeKey = "test_scope_dedup",
            settings = NotificationSettings(dueReminderDaysBefore = 3, budgetAlertThresholdPercent = 80),
            reminders = allReminders,
            spendingLimitStatus = statusAt80,
            todayIso = "2026-11-15"
        )
        assertEquals(2, shadowNotificationManager.allNotifications.size)

        // Repeating on same day/tier does not spam duplicate notifications
        dispatcher.evaluateAndDispatch(
            scopeKey = "test_scope_dedup",
            settings = NotificationSettings(dueReminderDaysBefore = 3, budgetAlertThresholdPercent = 80),
            reminders = allReminders,
            spendingLimitStatus = statusAt80,
            todayIso = "2026-11-15"
        )
        assertEquals(2, shadowNotificationManager.allNotifications.size)
    }

    @Test
    fun `UT-65 SettingsScreen notification controls update preferences, send test notification, and disable sub-toggles when off`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.cancelAll()

        var prefsState by mutableStateOf(UserPreferences())
        val messages = mutableListOf<String>()

        composeRule.setContent {
            TicketFlowTheme {
                SettingsScreen(
                    sessionLabel = "Prueba Local",
                    isLocalTest = true,
                    preferences = prefsState,
                    onSelectDefaultCurrency = {},
                    onToggleFavoriteCurrency = {},
                    onSelectExportFormat = {},
                    onUpdateNotificationSettings = { transform ->
                        prefsState = prefsState.copy(
                            notificationSettings = transform(prefsState.notificationSettings)
                        )
                    },
                    onShowMessage = { messages.add(it) },
                    onResetPreferences = { prefsState = UserPreferences() },
                    onBack = {}
                )
            }
        }

        // Verify exact vertical order: Notifications -> Reminders & Alerts -> Currency -> Export Format
        val indexForKey = composeRule.onNodeWithTag("settings_list")
            .fetchSemanticsNode()
            .config[SemanticsProperties.IndexForKey]
        val notificationsIdx = indexForKey("notifications_card")
        val remindersIdx = indexForKey("reminders_alerts_card")
        val currencyIdx = indexForKey("currency_card")
        val exportIdx = indexForKey("export_format_card")
        assertTrue(notificationsIdx in 0 until remindersIdx)
        assertTrue(remindersIdx < currencyIdx)
        assertTrue(currencyIdx < exportIdx)

        // Change anticipation days to 7 and budget threshold to 90%
        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_reminders_alerts_card"))
        composeRule.onNodeWithTag("settings_notifications_due_days_7").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(7, prefsState.notificationSettings.dueReminderDaysBefore)

        composeRule.onNodeWithTag("settings_notifications_budget_threshold_90").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(90, prefsState.notificationSettings.budgetAlertThresholdPercent)

        // Send live test notification when enabled & permission granted
        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_notifications_card"))
        composeRule.onNodeWithTag("settings_notifications_test_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(messages.contains("Notificación de prueba enviada"))
        assertEquals(1, shadowOf(manager).allNotifications.size)

        // Toggle master switch OFF -> disables sub-switches in Reminders & Alerts card
        composeRule.onNodeWithTag("settings_notifications_master_switch").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertFalse(prefsState.notificationSettings.notificationsEnabled)
        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_reminders_alerts_card"))
        composeRule.onNodeWithTag("settings_notifications_due_switch").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("settings_notifications_budget_switch").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `UT-66 ExpensesViewModel updates NotificationSettings and dispatches alerts through ViewModel flow`() = runTest {
        val store = FakeExpenseStore()
        val prefsStore = InMemoryUserPreferencesStore()
        val fixedNow = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse("2026-11-15")!!
        var dispatchedCount = 0
        val spyDispatcher = object : TicketFlowNotificationDispatcher {
            override fun evaluateAndDispatch(
                scopeKey: String,
                settings: NotificationSettings,
                reminders: List<RecurringBillReminder>,
                spendingLimitStatus: MonthlySpendingLimitStatus,
                todayIso: String
            ) {
                dispatchedCount++
            }
        }
        val viewModel = ExpensesViewModel(
            repository = store,
            aiRepository = ReceiptAiRepository(),
            currentUserId = "user_a",
            preferencesStore = prefsStore,
            currentDateProvider = { fixedNow },
            notificationDispatcher = spyDispatcher
        )

        viewModel.updateNotificationSettings { it.copy(dueReminderDaysBefore = 1, budgetAlertThresholdPercent = 75) }
        composeRule.waitForIdle()
        assertEquals(1, prefsStore.getPreferences("user_a").notificationSettings.dueReminderDaysBefore)
        assertEquals(75, prefsStore.getPreferences("user_a").notificationSettings.budgetAlertThresholdPercent)

        val readyData = viewModel.viewData.value.copy(uiState = ExpensesUiState.Success(emptyList()))
        viewModel.evaluateNotificationsIfReady(readyData, prefsStore.getPreferences("user_a").notificationSettings)
        assertEquals(1, dispatchedCount)
    }

    @Test
    fun `UT-67 SettingsScreen renders all notification and reset buttons single-line and unclipped on 360dp compact width`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        composeRule.setContent {
            TicketFlowTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp)) {
                    SettingsScreen(
                        sessionLabel = "Prueba Local",
                        isLocalTest = true,
                        preferences = UserPreferences(),
                        onSelectDefaultCurrency = {},
                        onToggleFavoriteCurrency = {},
                        onSelectExportFormat = {},
                        onResetPreferences = {},
                        onBack = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_notifications_card"))

        val assertUnclippedButtonText = { buttonTag: String, expectedLabel: String ->
            val buttonNode = composeRule.onNodeWithTag(buttonTag)
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
                .fetchSemanticsNode()

            val textNode = composeRule.onNodeWithText(expectedLabel, useUnmergedTree = true)
                .assertIsDisplayed()
                .fetchSemanticsNode()
            val layoutResults = mutableListOf<TextLayoutResult>()
            textNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layoutResults)
            val layout = layoutResults.firstOrNull()
            assertTrue("Expected TextLayoutResult for '$expectedLabel'", layout != null)
            assertEquals("Expected single line for '$expectedLabel'", 1, layout!!.lineCount)
            assertFalse("Expected no vertical overflow for '$expectedLabel'", layout.didOverflowHeight)

            val buttonBounds = buttonNode.boundsInRoot
            val textBounds = textNode.boundsInRoot
            assertTrue(
                "Expected '$expectedLabel' left/right bounds ($textBounds) within button ($buttonBounds)",
                textBounds.left >= buttonBounds.left && textBounds.right <= buttonBounds.right
            )
            assertTrue(
                "Expected '$expectedLabel' top/bottom bounds ($textBounds) within button ($buttonBounds)",
                textBounds.top >= buttonBounds.top && textBounds.bottom <= buttonBounds.bottom
            )
        }

        assertUnclippedButtonText("settings_notifications_grant_button", "Conceder permiso")
        assertUnclippedButtonText("settings_notifications_test_button", "Probar notificación")
        assertUnclippedButtonText("settings_notifications_system_button", "Ajustes del sistema")

        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_reset_button"))
        assertUnclippedButtonText("settings_reset_button", "Restablecer preferencias")
    }

    @Test
    fun `UT-70 End-to-end Settings notification config, currency default, monthly limit, and AndroidNotificationDispatcher persistence flow`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.getSharedPreferences("ticketflow_user_preferences", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("ticketflow_notification_dispatch_state", Context.MODE_PRIVATE).edit().clear().commit()

        val manager = app.getSystemService(NotificationManager::class.java)
        manager.cancelAll()

        val store = FakeExpenseStore()
        store.setExpenses(
            listOf(
                Expense(
                    id = "rec_antel_e2e",
                    userId = "user_e2e",
                    merchantName = "Antel Fibra",
                    totalAmount = 1950.0,
                    taxAmount = 351.0,
                    subtotalAmount = 1599.0,
                    currency = "UYU",
                    category = ExpenseCategory.SERVICES.name,
                    receiptDate = "2026-10-16",
                    monthKey = "2026-10",
                    source = ExpenseSource.MANUAL.name,
                    recurring = true,
                    dueDayOfMonth = 16
                ),
                Expense(
                    id = "usd_cloud_e2e",
                    userId = "user_e2e",
                    merchantName = "Cloud Hosting",
                    totalAmount = 85.0,
                    taxAmount = 0.0,
                    subtotalAmount = 85.0,
                    currency = "USD",
                    category = ExpenseCategory.TECHNOLOGY.name,
                    receiptDate = "2026-11-10",
                    monthKey = "2026-11",
                    source = ExpenseSource.MANUAL.name
                )
            )
        )

        val fixedNow = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse("2026-11-15")!!
        val scopeKey = SharedPreferencesUserPreferencesStore.scopeKey("user_e2e", isLocalTest = false)
        val prefsStore = SharedPreferencesUserPreferencesStore(app)
        val realDispatcher = AndroidNotificationDispatcher(app)

        val viewModel = ExpensesViewModel(
            repository = store,
            aiRepository = ReceiptAiRepository(),
            currentUserId = "user_e2e",
            preferencesStore = prefsStore,
            preferenceScopeKey = scopeKey,
            currentDateProvider = { fixedNow },
            notificationDispatcher = realDispatcher
        )

        composeRule.setContent {
            val prefs by viewModel.userPreferences.collectAsStateWithLifecycle()
            val liveViewData by viewModel.viewData.collectAsStateWithLifecycle()
            check(liveViewData.currentMonthKey.isNotEmpty())
            TicketFlowTheme {
                Box(
                    modifier = Modifier
                        .width(400.dp)
                        .height(800.dp)
                ) {
                    SettingsScreen(
                        sessionLabel = "usuario@ejemplo.com",
                        isLocalTest = false,
                        preferences = prefs,
                        onSelectDefaultCurrency = viewModel::setDefaultCurrency,
                        onToggleFavoriteCurrency = viewModel::toggleFavoriteCurrency,
                        onSelectExportFormat = viewModel::setPreferredExportFormat,
                        onUpdateNotificationSettings = viewModel::updateNotificationSettings,
                        onShowMessage = viewModel::emitNotificationMessage,
                        onResetPreferences = viewModel::resetPreferences,
                        onBack = {}
                    )
                }
            }
        }

        composeRule.waitUntil(3000L) {
            viewModel.viewData.value.uiState is ExpensesUiState.Success
        }

        // 1. Configure reminder anticipation (3 days) & budget threshold (80%)
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_reminders_alerts_card"))
        composeRule.onNodeWithTag("settings_notifications_due_days_3").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_notifications_budget_threshold_80").performScrollTo().performClick()
        composeRule.waitForIdle()

        // 2. Verify default UYU is pre-populated in dropdown and switch to USD
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_currency_card"))
        composeRule.onNodeWithTag("settings_currency_dropdown").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("UYU — Peso uruguayo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_currency_dropdown").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_currency_USD").performClick()
        composeRule.waitForIdle()

        // 3. Switch preferred export format to PDF
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_export_format_card"))
        composeRule.onNode(hasText("PDF")).performScrollTo().performClick()
        composeRule.waitForIdle()

        // 4. Set monthly spending limit to 100 USD -> 85 USD spent (85% >= 80% warning)
        viewModel.setMonthlySpendingLimit(100.0)
        composeRule.waitUntil(3000L) {
            val status = viewModel.viewData.value.spendingLimitStatus
            status.currency == "USD" && status.limitAmount == 100.0 && status.spentAmount == 85.0
        }

        val readyData = viewModel.viewData.value
        assertEquals(85, readyData.spendingLimitStatus.percentageUsed)
        assertTrue(readyData.spendingLimitStatus.isWarning)
        assertFalse(readyData.spendingLimitStatus.isExceeded)

        // 5. Evaluate notifications via real dispatcher -> posts both due reminder + budget alert
        viewModel.evaluateNotificationsIfReady(readyData, viewModel.userPreferences.value.notificationSettings)
        assertEquals(2, shadowOf(manager).allNotifications.size)

        // 6. Verify SharedPreferences persistence across a new ViewModel instance
        val reloadedViewModel = ExpensesViewModel(
            repository = store,
            aiRepository = ReceiptAiRepository(),
            currentUserId = "user_e2e",
            preferencesStore = SharedPreferencesUserPreferencesStore(app),
            preferenceScopeKey = scopeKey,
            currentDateProvider = { fixedNow }
        )
        val reloadedPrefs = reloadedViewModel.userPreferences.value
        assertEquals("USD", reloadedPrefs.defaultCurrency)
        assertEquals(ExportFormat.PDF, reloadedPrefs.preferredExportFormat)
        assertEquals(100.0, reloadedPrefs.monthlySpendingLimit, 0.01)
        assertEquals(3, reloadedPrefs.notificationSettings.dueReminderDaysBefore)
        assertEquals(80, reloadedPrefs.notificationSettings.budgetAlertThresholdPercent)

        reloadedViewModel.startManualDraft()
        val scanReview = reloadedViewModel.scanState.value as ScanUiState.Reviewing
        assertEquals("USD", scanReview.draft.currency)
    }
}
