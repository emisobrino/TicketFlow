package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.R
import com.example.core.AndroidNotificationDispatcher
import com.example.data.model.CurrencyCatalog
import com.example.data.model.CurrencyOption
import com.example.data.model.ExportFormat
import com.example.data.preferences.NotificationSettings
import com.example.data.preferences.UserPreferences

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    sessionLabel: String,
    isLocalTest: Boolean,
    preferences: UserPreferences,
    onSelectDefaultCurrency: (String) -> Unit,
    onToggleFavoriteCurrency: (String) -> Unit,
    onSelectExportFormat: (ExportFormat) -> Unit,
    onUpdateNotificationSettings: ((NotificationSettings) -> NotificationSettings) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onResetPreferences: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showResetDialog by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .testTag("settings_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "session_card") {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = if (isLocalTest) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                        }
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isLocalTest) "Sesión en modo prueba local" else "Cuenta Google activa",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = sessionLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Estas preferencias se guardan offline solo en este dispositivo e independientes para esta sesión.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 1. Notificaciones (arriba)
            item(key = "notifications_card") {
                NotificationGeneralCard(
                    settings = preferences.notificationSettings,
                    onUpdateSettings = onUpdateNotificationSettings,
                    onShowMessage = onShowMessage
                )
            }

            // 2. Vencimientos y alertas de límites
            item(key = "reminders_alerts_card") {
                RemindersAndBudgetAlertsCard(
                    settings = preferences.notificationSettings,
                    onUpdateSettings = onUpdateNotificationSettings
                )
            }

            // 3. Moneda (dropdown con predeterminada definida)
            item(key = "currency_card") {
                DefaultCurrencySettingsCard(
                    defaultCurrency = preferences.defaultCurrency,
                    favoriteCurrencies = preferences.favoriteCurrencies,
                    onSelectDefaultCurrency = onSelectDefaultCurrency,
                    onToggleFavoriteCurrency = onToggleFavoriteCurrency
                )
            }

            // 4. Formato de exportación
            item(key = "export_format_card") {
                ExportFormatSettingsCard(
                    preferredExportFormat = preferences.preferredExportFormat,
                    onSelectExportFormat = onSelectExportFormat
                )
            }

            // 5. Restablecimiento de preferencias
            item(key = "reset_card") {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Restablecimiento de preferencias",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Restaura UYU, sin monedas favoritas, formato CSV y notificaciones por defecto únicamente en estas preferencias. Tus recibos permanecen intactos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { showResetDialog = true },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_reset_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_reset_action),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(R.string.settings_reset_title)) },
            text = { Text(stringResource(R.string.settings_reset_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        onResetPreferences()
                    },
                    modifier = Modifier.testTag("settings_reset_confirm_button")
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun NotificationGeneralCard(
    settings: NotificationSettings,
    onUpdateSettings: ((NotificationSettings) -> NotificationSettings) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var hasRuntimePermission by remember {
        mutableStateOf(AndroidNotificationDispatcher.hasRuntimeNotificationPermission(context))
    }
    var systemEnabled by remember {
        mutableStateOf(AndroidNotificationDispatcher.areSystemNotificationsEnabled(context))
    }
    var sendTestAfterGrant by remember { mutableStateOf(false) }

    val refreshSystemStatus = {
        hasRuntimePermission = AndroidNotificationDispatcher.hasRuntimeNotificationPermission(context)
        systemEnabled = AndroidNotificationDispatcher.areSystemNotificationsEnabled(context)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refreshSystemStatus()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshSystemStatus()
        if (granted) {
            AndroidNotificationDispatcher.ensureNotificationChannels(context)
            onUpdateSettings { it.copy(notificationsEnabled = true) }
            if (sendTestAfterGrant) {
                sendTestAfterGrant = false
                if (AndroidNotificationDispatcher.sendTestNotification(context)) {
                    onShowMessage("Notificación de prueba enviada")
                }
            } else {
                onShowMessage("Permiso de notificaciones concedido")
            }
        } else {
            sendTestAfterGrant = false
            onShowMessage("Permiso denegado. Puedes activarlo desde los ajustes del sistema.")
        }
    }

    val requestPermissionOrOpenSettings = { triggerTestOnGrant: Boolean ->
        if (AndroidNotificationDispatcher.requiresRuntimePermission() && !hasRuntimePermission) {
            sendTestAfterGrant = triggerTestOnGrant
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            AndroidNotificationDispatcher.openSystemNotificationSettings(context)
        }
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("settings_notifications_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (settings.notificationsEnabled) {
                        Icons.Rounded.NotificationsActive
                    } else {
                        Icons.Rounded.NotificationsOff
                    },
                    contentDescription = null,
                    tint = if (settings.notificationsEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_notifications_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(R.string.settings_notifications_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (settings.notificationsEnabled && !systemEnabled) {
                val permissionMessage = if (AndroidNotificationDispatcher.requiresRuntimePermission() && !hasRuntimePermission) {
                    stringResource(R.string.settings_notifications_permission_needed)
                } else {
                    stringResource(R.string.settings_notifications_disabled_os)
                }
                val permissionActionLabel = if (AndroidNotificationDispatcher.requiresRuntimePermission() && !hasRuntimePermission) {
                    stringResource(R.string.settings_notifications_grant_permission)
                } else {
                    stringResource(R.string.settings_notifications_system)
                }
                val fontScale = LocalDensity.current.fontScale
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.testTag("settings_notifications_permission_banner")
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        val useInlineBannerAction = maxWidth >= 360.dp && fontScale <= 1.15f
                        if (useInlineBannerAction) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsPaused,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = permissionMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { requestPermissionOrOpenSettings(false) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_notifications_grant_button")
                                ) {
                                    Text(
                                        text = permissionActionLabel,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsPaused,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(18.dp)
                                    )
                                    Text(
                                        text = permissionMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                TextButton(
                                    onClick = { requestPermissionOrOpenSettings(false) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_notifications_grant_button")
                                ) {
                                    Text(
                                        text = permissionActionLabel,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }

            NotificationSwitchRow(
                title = stringResource(R.string.settings_notifications_master),
                subtitle = stringResource(R.string.settings_notifications_master_desc),
                checked = settings.notificationsEnabled,
                enabled = true,
                switchTag = "settings_notifications_master_switch",
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(notificationsEnabled = checked) }
                    if (checked && AndroidNotificationDispatcher.requiresRuntimePermission() && !hasRuntimePermission) {
                        sendTestAfterGrant = false
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (checked) {
                        AndroidNotificationDispatcher.ensureNotificationChannels(context)
                    }
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            val onSendTestClick = {
                refreshSystemStatus()
                if (!settings.notificationsEnabled) {
                    onShowMessage("Activa las notificaciones primero para probarlas.")
                } else if (AndroidNotificationDispatcher.requiresRuntimePermission() && !hasRuntimePermission) {
                    requestPermissionOrOpenSettings(true)
                } else if (!systemEnabled) {
                    onShowMessage("Activa las notificaciones en los ajustes del sistema.")
                    AndroidNotificationDispatcher.openSystemNotificationSettings(context)
                } else if (AndroidNotificationDispatcher.sendTestNotification(context)) {
                    onShowMessage("Notificación de prueba enviada")
                } else {
                    onShowMessage("No se pudo enviar la notificación en este momento.")
                }
            }
            val fontScale = LocalDensity.current.fontScale
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val useSideBySide = maxWidth >= 340.dp && fontScale <= 1.15f
                if (useSideBySide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onSendTestClick,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_notifications_test_button")
                        ) {
                            Text(
                                text = stringResource(R.string.settings_notifications_test),
                                textAlign = TextAlign.Center
                            )
                        }

                        TextButton(
                            onClick = { AndroidNotificationDispatcher.openSystemNotificationSettings(context) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_notifications_system_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.settings_notifications_system),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onSendTestClick,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_notifications_test_button")
                        ) {
                            Text(
                                text = stringResource(R.string.settings_notifications_test),
                                textAlign = TextAlign.Center
                            )
                        }

                        TextButton(
                            onClick = { AndroidNotificationDispatcher.openSystemNotificationSettings(context) },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_notifications_system_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.settings_notifications_system),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemindersAndBudgetAlertsCard(
    settings: NotificationSettings,
    onUpdateSettings: ((NotificationSettings) -> NotificationSettings) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (settings.notificationsEnabled) 1f else 0.58f)
            .testTag("settings_reminders_alerts_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_reminders_alerts_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(R.string.settings_reminders_alerts_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            NotificationSwitchRow(
                title = stringResource(R.string.settings_notifications_due_title),
                subtitle = stringResource(R.string.settings_notifications_due_desc),
                checked = settings.dueRemindersEnabled,
                enabled = settings.notificationsEnabled,
                switchTag = "settings_notifications_due_switch",
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(dueRemindersEnabled = checked) }
                }
            )

            AnimatedVisibility(visible = settings.notificationsEnabled && settings.dueRemindersEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_notifications_due_days_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NotificationSettings.SUPPORTED_DAYS_BEFORE.forEach { days ->
                            val selected = settings.dueReminderDaysBefore == days
                            val label = when (days) {
                                0 -> "Mismo día"
                                1 -> "1 día antes"
                                else -> "$days días antes"
                            }
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdateSettings { it.copy(dueReminderDaysBefore = days) }
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("settings_notifications_due_days_$days")
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            NotificationSwitchRow(
                title = stringResource(R.string.settings_notifications_budget_title),
                subtitle = stringResource(R.string.settings_notifications_budget_desc),
                checked = settings.budgetAlertsEnabled,
                enabled = settings.notificationsEnabled,
                switchTag = "settings_notifications_budget_switch",
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(budgetAlertsEnabled = checked) }
                }
            )

            AnimatedVisibility(visible = settings.notificationsEnabled && settings.budgetAlertsEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_notifications_budget_threshold_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NotificationSettings.SUPPORTED_BUDGET_THRESHOLDS.forEach { percent ->
                            val selected = settings.budgetAlertThresholdPercent == percent
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdateSettings { it.copy(budgetAlertThresholdPercent = percent) }
                                },
                                label = { Text("$percent%") },
                                modifier = Modifier.testTag("settings_notifications_budget_threshold_$percent")
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DefaultCurrencySettingsCard(
    defaultCurrency: String,
    favoriteCurrencies: Set<String>,
    onSelectDefaultCurrency: (String) -> Unit,
    onToggleFavoriteCurrency: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val partitioned = remember(favoriteCurrencies) {
        CurrencyCatalog.partitionForSettings(favoriteCurrencies)
    }
    val selectedOption = CurrencyCatalog.findByCode(defaultCurrency)
        ?: CurrencyCatalog.findByCode(CurrencyCatalog.DEFAULT_CURRENCY_CODE)
    val displayText = if (selectedOption != null) {
        "${selectedOption.code} — ${selectedOption.nameEs}"
    } else {
        defaultCurrency
    }
    val isDefaultFavorite = defaultCurrency in favoriteCurrencies

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("settings_currency_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CurrencyExchange,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_currency_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(R.string.settings_currency_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = !expanded },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedTextField(
                        value = displayText,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.settings_currency_dropdown_label)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        singleLine = true,
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                            .testTag("settings_currency_dropdown")
                    )

                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        if (partitioned.favorites.isNotEmpty()) {
                            Text(
                                text = "Favoritas",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .testTag("settings_favorites_section")
                            )
                            partitioned.favorites.forEach { option ->
                                SettingsCurrencyDropdownItem(
                                    option = option,
                                    isDefault = option.code == defaultCurrency,
                                    isFavorite = true,
                                    itemTag = "settings_fav_currency_${option.code}",
                                    starTag = "settings_fav_star_${option.code}",
                                    onSelect = {
                                        onSelectDefaultCurrency(option.code)
                                        expanded = false
                                    },
                                    onToggleFavorite = { onToggleFavoriteCurrency(option.code) }
                                )
                            }
                            HorizontalDivider()
                        }

                        Text(
                            text = "Todas",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .testTag("settings_all_section")
                        )
                        partitioned.all.forEach { option ->
                            SettingsCurrencyDropdownItem(
                                option = option,
                                isDefault = option.code == defaultCurrency,
                                isFavorite = option.code in favoriteCurrencies,
                                itemTag = "settings_currency_${option.code}",
                                starTag = "settings_star_${option.code}",
                                onSelect = {
                                    onSelectDefaultCurrency(option.code)
                                    expanded = false
                                },
                                onToggleFavorite = { onToggleFavoriteCurrency(option.code) }
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { onToggleFavoriteCurrency(defaultCurrency) },
                    modifier = Modifier.testTag("settings_default_currency_star")
                ) {
                    Icon(
                        imageVector = if (isDefaultFavorite) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (isDefaultFavorite) {
                            "Quitar $defaultCurrency de favoritas"
                        } else {
                            "Marcar $defaultCurrency como favorita"
                        },
                        tint = if (isDefaultFavorite) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            if (partitioned.favorites.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Favoritas rápidas",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        partitioned.favorites.forEach { option ->
                            val isSelected = option.code == defaultCurrency
                            InputChip(
                                selected = isSelected,
                                onClick = { onSelectDefaultCurrency(option.code) },
                                label = { Text(option.code) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("settings_quick_fav_${option.code}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCurrencyDropdownItem(
    option: CurrencyOption,
    isDefault: Boolean,
    isFavorite: Boolean,
    itemTag: String,
    starTag: String,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Text(
                text = if (isDefault) "${option.code} — ${option.nameEs} (Predeterminada)" else "${option.code} — ${option.nameEs}",
                fontWeight = if (isDefault) FontWeight.SemiBold else FontWeight.Normal
            )
        },
        leadingIcon = if (isDefault) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Predeterminada",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else null,
        trailingIcon = {
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.testTag(starTag)
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (isFavorite) "Quitar ${option.code} de favoritas" else "Marcar ${option.code} como favorita",
                    tint = if (isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        },
        onClick = onSelect,
        modifier = Modifier.testTag(itemTag)
    )
}

@Composable
private fun ExportFormatSettingsCard(
    preferredExportFormat: ExportFormat,
    onSelectExportFormat: (ExportFormat) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("settings_export_format_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Formato de exportación preferido",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Se usará como opción inicial en Reportes; podrás cambiarlo puntualmente al exportar.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ExportFormat.entries.forEachIndexed { index, format ->
                    val selected = preferredExportFormat == format
                    SegmentedButton(
                        selected = selected,
                        onClick = { onSelectExportFormat(format) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = ExportFormat.entries.size
                        ),
                        icon = {
                            Icon(
                                imageVector = if (format == ExportFormat.PDF) {
                                    Icons.Rounded.PictureAsPdf
                                } else {
                                    Icons.Rounded.Description
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_format_${format.name}")
                    ) {
                        Text(
                            text = format.label,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    switchTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(switchTag)
        )
    }
}
