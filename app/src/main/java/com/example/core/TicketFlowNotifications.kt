package com.example.core

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.RecurringBillReminder
import com.example.data.model.RecurringReminderStatus
import com.example.data.preferences.NotificationSettings
import com.example.ui.components.formatCurrencyWithCode
import com.example.ui.viewmodel.MonthlySpendingLimitStatus

enum class BudgetAlertTier {
    NONE,
    THRESHOLD_REACHED,
    EXCEEDED
}

interface TicketFlowNotificationDispatcher {
    fun evaluateAndDispatch(
        scopeKey: String,
        settings: NotificationSettings,
        reminders: List<RecurringBillReminder>,
        spendingLimitStatus: MonthlySpendingLimitStatus,
        todayIso: String
    )
}

object NoOpNotificationDispatcher : TicketFlowNotificationDispatcher {
    override fun evaluateAndDispatch(
        scopeKey: String,
        settings: NotificationSettings,
        reminders: List<RecurringBillReminder>,
        spendingLimitStatus: MonthlySpendingLimitStatus,
        todayIso: String
    ) = Unit
}

object NotificationDecisionEngine {

    fun selectDueRemindersToNotify(
        settings: NotificationSettings,
        reminders: List<RecurringBillReminder>
    ): List<RecurringBillReminder> {
        if (!settings.notificationsEnabled || !settings.dueRemindersEnabled) return emptyList()
        val windowDays = NotificationSettings.sanitizeDaysBefore(settings.dueReminderDaysBefore)
        return reminders.filter { reminder ->
            reminder.isPendingAction && (
                reminder.status == RecurringReminderStatus.OVERDUE ||
                    reminder.daysUntilDue <= windowDays
                )
        }
    }

    fun evaluateBudgetAlertTier(
        settings: NotificationSettings,
        status: MonthlySpendingLimitStatus
    ): BudgetAlertTier {
        if (!settings.notificationsEnabled || !settings.budgetAlertsEnabled) return BudgetAlertTier.NONE
        if (status.isLoading || !status.errorMessage.isNullOrBlank() || status.limitAmount <= 0.0) {
            return BudgetAlertTier.NONE
        }
        val threshold = NotificationSettings.sanitizeBudgetThreshold(settings.budgetAlertThresholdPercent)
        return when {
            status.isExceeded -> BudgetAlertTier.EXCEEDED
            status.percentageUsed >= threshold -> BudgetAlertTier.THRESHOLD_REACHED
            else -> BudgetAlertTier.NONE
        }
    }
}

class AndroidNotificationDispatcher(
    context: Context
) : TicketFlowNotificationDispatcher {

    private val appContext = context.applicationContext
    private val historyPrefs = appContext.getSharedPreferences(HISTORY_PREFS_FILE, Context.MODE_PRIVATE)

    override fun evaluateAndDispatch(
        scopeKey: String,
        settings: NotificationSettings,
        reminders: List<RecurringBillReminder>,
        spendingLimitStatus: MonthlySpendingLimitStatus,
        todayIso: String
    ) {
        if (!canPostNotifications(appContext)) return
        ensureNotificationChannels(appContext)

        val dueReminders = NotificationDecisionEngine.selectDueRemindersToNotify(settings, reminders)
        if (dueReminders.isNotEmpty()) {
            val dueIdsKey = dueReminders.joinToString(",") { "${it.templateExpense.id}:${it.status.name}" }
            val dueDedupKey = "${scopeKey}__due__${todayIso}__$dueIdsKey"
            if (!historyPrefs.getBoolean(dueDedupKey, false)) {
                postDueReminderNotification(appContext, dueReminders)
                historyPrefs.edit().putBoolean(dueDedupKey, true).apply()
            }
        }

        val budgetTier = NotificationDecisionEngine.evaluateBudgetAlertTier(settings, spendingLimitStatus)
        if (budgetTier != BudgetAlertTier.NONE && spendingLimitStatus.monthKey.isNotBlank()) {
            val threshold = NotificationSettings.sanitizeBudgetThreshold(settings.budgetAlertThresholdPercent)
            val budgetDedupKey = "${scopeKey}__budget__${spendingLimitStatus.monthKey}__${budgetTier.name}__$threshold"
            if (!historyPrefs.getBoolean(budgetDedupKey, false)) {
                postBudgetAlertNotification(appContext, spendingLimitStatus, budgetTier)
                historyPrefs.edit().putBoolean(budgetDedupKey, true).apply()
            }
        }
    }

    companion object {
        const val CHANNEL_DUE_REMINDERS = "ticketflow_due_reminders"
        const val CHANNEL_BUDGET_ALERTS = "ticketflow_budget_alerts"

        private const val HISTORY_PREFS_FILE = "ticketflow_notification_history"
        private const val NOTIFICATION_ID_DUE = 4101
        private const val NOTIFICATION_ID_BUDGET = 4102
        private const val NOTIFICATION_ID_TEST = 4103

        fun requiresRuntimePermission(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        fun hasRuntimeNotificationPermission(context: Context): Boolean {
            if (!requiresRuntimePermission()) return true
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }

        fun areSystemNotificationsEnabled(context: Context): Boolean {
            return hasRuntimeNotificationPermission(context) &&
                NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        private fun canPostNotifications(context: Context): Boolean {
            return areSystemNotificationsEnabled(context)
        }

        fun ensureNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return

            val dueChannel = NotificationChannel(
                CHANNEL_DUE_REMINDERS,
                "Vencimientos recurrentes",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Recordatorios de gastos mensuales próximos a vencer o vencidos."
            }
            val budgetChannel = NotificationChannel(
                CHANNEL_BUDGET_ALERTS,
                "Alertas de presupuesto mensual",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Avisos cuando tu gasto mensual alcanza o supera el umbral configurado."
            }
            manager.createNotificationChannel(dueChannel)
            manager.createNotificationChannel(budgetChannel)
        }

        fun sendTestNotification(context: Context): Boolean {
            if (!canPostNotifications(context)) return false
            ensureNotificationChannels(context)
            val notification = NotificationCompat.Builder(context, CHANNEL_DUE_REMINDERS)
                .setSmallIcon(R.drawable.ic_notification_ticketflow)
                .setContentTitle("Notificaciones de TicketFlow activas")
                .setContentText("Recibirás aquí tus recordatorios de vencimientos y alertas de presupuesto.")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(createLaunchIntent(context))
                .build()

            return postSafely(context, NOTIFICATION_ID_TEST, notification)
        }

        fun openSystemNotificationSettings(context: Context) {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            runCatching {
                context.startActivity(intent)
            }.onFailure {
                val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(fallback) }
            }
        }

        private fun postDueReminderNotification(
            context: Context,
            reminders: List<RecurringBillReminder>
        ) {
            val first = reminders.first()
            val title = if (reminders.size == 1) {
                if (first.status == RecurringReminderStatus.OVERDUE) {
                    "Vencimiento atrasado: ${first.merchantName}"
                } else {
                    "Próximo vencimiento: ${first.merchantName}"
                }
            } else {
                "Tienes ${reminders.size} gastos recurrentes pendientes"
            }

            val body = if (reminders.size == 1) {
                val amountText = formatCurrencyWithCode(first.estimatedAmount, first.currency)
                when {
                    first.daysUntilDue < 0 -> "Venció hace ${-first.daysUntilDue} d • Estimado $amountText"
                    first.daysUntilDue == 0 -> "Vence hoy • Estimado $amountText"
                    else -> "Vence en ${first.daysUntilDue} ${if (first.daysUntilDue == 1) "día" else "días"} • $amountText"
                }
            } else {
                reminders.take(3).joinToString(" • ") { it.merchantName }
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_DUE_REMINDERS)
                .setSmallIcon(R.drawable.ic_notification_ticketflow)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(createLaunchIntent(context))
                .build()

            postSafely(context, NOTIFICATION_ID_DUE, notification)
        }

        private fun postBudgetAlertNotification(
            context: Context,
            status: MonthlySpendingLimitStatus,
            tier: BudgetAlertTier
        ) {
            val spentLabel = formatCurrencyWithCode(status.spentAmount, status.currency)
            val limitLabel = formatCurrencyWithCode(status.limitAmount, status.currency)
            val title = if (tier == BudgetAlertTier.EXCEEDED) {
                "Límite mensual superado (${status.percentageUsed}%)"
            } else {
                "Presupuesto al ${status.percentageUsed}% del límite"
            }
            val body = "Llevas $spentLabel de $limitLabel en ${status.monthKey}."

            val notification = NotificationCompat.Builder(context, CHANNEL_BUDGET_ALERTS)
                .setSmallIcon(R.drawable.ic_notification_ticketflow)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(createLaunchIntent(context))
                .build()

            postSafely(context, NOTIFICATION_ID_BUDGET, notification)
        }

        private fun createLaunchIntent(context: Context): PendingIntent {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        @SuppressLint("MissingPermission")
        private fun postSafely(
            context: Context,
            id: Int,
            notification: android.app.Notification
        ): Boolean {
            if (!canPostNotifications(context)) return false
            return runCatching {
                NotificationManagerCompat.from(context).notify(id, notification)
                true
            }.getOrDefault(false)
        }
    }
}
