package com.example.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.core.AndroidNotificationDispatcher
import com.example.core.LocalTestSessionStore
import com.example.core.authStateFlow
import com.example.core.signOutUser
import com.example.data.local.LocalExpenseRepository
import com.example.data.local.TicketFlowDatabase
import com.example.data.model.ExportFormat
import com.example.data.preferences.SharedPreferencesUserPreferencesStore
import com.example.data.repository.AndroidReceiptAttachmentStorage
import com.example.data.repository.ExpenseRepository
import com.example.data.repository.ReceiptAiRepository
import com.example.ui.components.ExpenseDetailContent
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExpensesScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.ScanAndReviewSheet
import com.example.ui.screens.SettingsScreen
import com.example.ui.viewmodel.ExpensesViewModel
import com.example.ui.viewmodel.ScanUiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

sealed interface ActiveSession {
    val userId: String
    val displayLabel: String
    val isLocalTest: Boolean
    val sessionKey: String

    data class GoogleCloud(val user: FirebaseUser) : ActiveSession {
        override val userId: String = user.uid
        override val displayLabel: String = user.displayName ?: user.email ?: "TicketFlow"
        override val isLocalTest: Boolean = false
        override val sessionKey: String = "cloud_${user.uid}"
    }

    data class LocalTest(
        override val userId: String = LocalTestSessionStore.LOCAL_TEST_USER_ID,
        override val displayLabel: String = LocalTestSessionStore.LOCAL_TEST_DISPLAY_NAME
    ) : ActiveSession {
        override val isLocalTest: Boolean = true
        override val sessionKey: String = "local_$userId"
    }
}

private enum class AppTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD(R.string.nav_dashboard, Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    EXPENSES(R.string.nav_expenses, Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
    REPORTS(R.string.nav_reports, Icons.Filled.Assessment, Icons.Outlined.Assessment)
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val context = LocalContext.current
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var isLocalTest by remember { mutableStateOf(LocalTestSessionStore.isLocalTestActive(context)) }

    val session: ActiveSession? = when {
        currentUser != null -> ActiveSession.GoogleCloud(currentUser!!)
        isLocalTest -> ActiveSession.LocalTest()
        else -> null
    }

    LaunchedEffect(currentUser?.uid) {
        if (currentUser != null && isLocalTest) {
            LocalTestSessionStore.setLocalTestActive(context, false)
            isLocalTest = false
        }
    }

    if (session == null) {
        AuthScreen(
            onAuthSuccess = {
                LocalTestSessionStore.setLocalTestActive(context, false)
                isLocalTest = false
            },
            onLocalTestLogin = {
                LocalTestSessionStore.setLocalTestActive(context, true)
                isLocalTest = true
            }
        )
    } else {
        key(session.sessionKey) {
            AuthenticatedShell(
                session = session,
                onExitLocalTest = {
                    LocalTestSessionStore.setLocalTestActive(context, false)
                    isLocalTest = false
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedShell(
    session: ActiveSession,
    onExitLocalTest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: ExpensesViewModel = viewModel(
        key = session.sessionKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dao = TicketFlowDatabase.getInstance(app).localExpenseDao()
                val store = if (session.isLocalTest) {
                    LocalExpenseRepository(dao)
                } else {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    ExpenseRepository(
                        db = FirebaseFirestore.getInstance(databaseId),
                        dao = dao
                    )
                }
                ExpensesViewModel(
                    repository = store,
                    aiRepository = ReceiptAiRepository(),
                    currentUserId = session.userId,
                    preferencesStore = SharedPreferencesUserPreferencesStore.getInstance(app),
                    preferenceScopeKey = SharedPreferencesUserPreferencesStore.scopeKey(
                        userId = session.userId,
                        isLocalTest = session.isLocalTest
                    ),
                    attachmentStorage = AndroidReceiptAttachmentStorage(app),
                    notificationDispatcher = AndroidNotificationDispatcher(app)
                )
            }
        }
    )

    val viewData by viewModel.viewData.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val selectedExpense by viewModel.selectedExpense.collectAsStateWithLifecycle()
    val pendingDuplicatePrompt by viewModel.pendingDuplicatePrompt.collectAsStateWithLifecycle()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val userPreferences by viewModel.userPreferences.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(AppTab.DASHBOARD) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(session.sessionKey) {
        if (!session.isLocalTest) {
            viewModel.syncPendingNow(silent = true)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(
        viewData.uiState,
        viewData.recurringReminders,
        viewData.spendingLimitStatus,
        userPreferences.notificationSettings
    ) {
        viewModel.evaluateNotificationsIfReady(
            data = viewData,
            settings = userPreferences.notificationSettings
        )
    }

    if (currentTab != AppTab.DASHBOARD && selectedExpense == null && !showSettings) {
        BackHandler {
            currentTab = AppTab.DASHBOARD
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = Color(0xFF012A1A),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(1.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.ticketflow_logo),
                                        contentDescription = stringResource(R.string.app_name),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge
                            )
                            if (session.isLocalTest) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.testTag("local_mode_badge")
                                ) {
                                    Text(
                                        text = stringResource(R.string.local_mode_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier.testTag("settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.action_settings)
                            )
                        }
                        IconButton(
                            onClick = { showSignOutDialog = true },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = stringResource(R.string.action_sign_out)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            floatingActionButton = {
                if (scanState is ScanUiState.Idle && !showSettings) {
                    ExtendedFloatingActionButton(
                        onClick = viewModel::openScanPicker,
                        icon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                        text = { Text(stringResource(R.string.action_scan_receipt)) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_scan_receipt")
                    )
                }
            },
            bottomBar = {
                if (!isWideLayout) {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_tab_${tab.name}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideLayout) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        Spacer(Modifier.weight(0.15f))
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("rail_tab_${tab.name}")
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }

                var pendingSaveTitle by remember { mutableStateOf("Reporte Contable") }
                val createPdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument(ExportFormat.PDF.mimeType)
                ) { targetUri ->
                    if (targetUri != null) {
                        viewModel.saveReportLocally(
                            context = context,
                            targetUri = targetUri,
                            format = ExportFormat.PDF,
                            reportTitle = pendingSaveTitle
                        )
                    }
                }
                val createCsvLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument(ExportFormat.CSV.mimeType)
                ) { targetUri ->
                    if (targetUri != null) {
                        viewModel.saveReportLocally(
                            context = context,
                            targetUri = targetUri,
                            format = ExportFormat.CSV,
                            reportTitle = pendingSaveTitle
                        )
                    }
                }

                val onSaveLocal: (ExportFormat, String) -> Unit = { format, title ->
                    pendingSaveTitle = title
                    val suggestedName = viewModel.suggestedReportFileName(format)
                    when (format) {
                        ExportFormat.PDF -> createPdfLauncher.launch(suggestedName)
                        ExportFormat.CSV -> createCsvLauncher.launch(suggestedName)
                    }
                }

                val onExportWithTitle: (ExportFormat, String) -> Unit = { format, title ->
                    viewModel.exportExpenses(context, format, title) { uri, exportedFormat ->
                        val subject = "${title.trim().ifBlank { "Reporte" }} (${exportedFormat.label}) — TicketFlow"
                        val chooserTitle = "Compartir reporte ${exportedFormat.label}"
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = exportedFormat.mimeType
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, subject)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(
                            Intent.createChooser(shareIntent, chooserTitle)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    if (!session.isLocalTest && pendingSyncCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .testTag("pending_sync_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudSync,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Text(
                                    text = "$pendingSyncCount ${if (pendingSyncCount == 1) "recibo pendiente" else "recibos pendientes"} en Room",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { viewModel.syncPendingNow(silent = false) },
                                    enabled = !isSyncing,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("sync_now_button")
                                ) {
                                    Text(if (isSyncing) "Sincronizando..." else "Sincronizar")
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (currentTab) {
                            AppTab.DASHBOARD -> DashboardScreen(
                                data = viewData,
                                fallbackCurrency = userPreferences.defaultCurrency,
                                onSelectMonth = viewModel::setMonthFilter,
                                onToggleCategory = viewModel::toggleCategoryFilter,
                                onClearFilters = viewModel::clearAllFilters,
                                onExpenseClick = viewModel::selectExpense,
                                onScanClick = viewModel::openScanPicker,
                                onViewAllExpenses = { currentTab = AppTab.EXPENSES },
                                onUpdateSpendingLimit = viewModel::setMonthlySpendingLimit,
                                onQuickRegisterRecurring = viewModel::quickRegisterRecurringReminder,
                                onEditRecurring = viewModel::openRecurringReminderInForm
                            )

                            AppTab.EXPENSES -> ExpensesScreen(
                                data = viewData,
                                selectedExpense = selectedExpense,
                                isWideLayout = isWideLayout,
                                onSearchChange = viewModel::setSearchQuery,
                                onSelectMonth = viewModel::setMonthFilter,
                                onToggleCategory = viewModel::toggleCategoryFilter,
                                onClearCategories = { viewModel.setCategoryFilters(emptySet()) },
                                onToggleDeductible = viewModel::toggleOnlyDeductible,
                                onSelectDeductibleFilter = viewModel::setDeductibleFilter,
                                onSelectCurrency = viewModel::setCurrencyFilter,
                                onSelectSource = viewModel::setSourceFilter,
                                onSelectSortOrder = viewModel::setSortOrder,
                                onClearFilters = viewModel::clearAllFilters,
                                onExpenseClick = viewModel::selectExpense,
                                onEditExpense = viewModel::startEditing,
                                onDeleteExpense = viewModel::deleteExpense,
                                onScanClick = viewModel::openScanPicker
                            )

                            AppTab.REPORTS -> ReportsScreen(
                                data = viewData,
                                preferredExportFormat = userPreferences.preferredExportFormat,
                                onExport = { format -> onExportWithTitle(format, "Reporte Contable") },
                                onExportWithTitle = onExportWithTitle,
                                onSaveLocal = onSaveLocal,
                                onSelectMonth = viewModel::setMonthFilter,
                                onToggleCategory = viewModel::toggleCategoryFilter,
                                onClearCategories = { viewModel.setCategoryFilters(emptySet()) },
                                onSelectDeductibleFilter = viewModel::setDeductibleFilter,
                                onSelectCurrency = viewModel::setCurrencyFilter,
                                onSelectSource = viewModel::setSourceFilter,
                                onSelectSortOrder = viewModel::setSortOrder,
                                onClearFilters = viewModel::clearAllFilters,
                                onScanClick = viewModel::openScanPicker
                            )
                        }
                    }
                }
            }
        }

        if (showSettings) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                SettingsScreen(
                    sessionLabel = session.displayLabel,
                    isLocalTest = session.isLocalTest,
                    preferences = userPreferences,
                    onSelectDefaultCurrency = viewModel::setDefaultCurrency,
                    onToggleFavoriteCurrency = viewModel::toggleFavoriteCurrency,
                    onSelectExportFormat = viewModel::setPreferredExportFormat,
                    onUpdateNotificationSettings = viewModel::updateNotificationSettings,
                    onShowMessage = viewModel::emitNotificationMessage,
                    onResetPreferences = viewModel::resetPreferences,
                    onBack = { showSettings = false }
                )
            }
        }
    }

    val activeDetail = selectedExpense
    if (activeDetail != null && !showSettings) {
        BoxWithConstraints {
            val isWide = maxWidth >= 600.dp
            if (!(isWide && currentTab == AppTab.EXPENSES)) {
                BackHandler { viewModel.selectExpense(null) }
                ModalBottomSheet(onDismissRequest = { viewModel.selectExpense(null) }) {
                    Box(modifier = Modifier.navigationBarsPadding()) {
                        ExpenseDetailContent(
                            expense = activeDetail,
                            onEdit = { viewModel.startEditing(activeDetail) },
                            onDelete = { viewModel.deleteExpense(activeDetail.id) }
                        )
                    }
                }
            }
        }
    }

    ScanAndReviewSheet(
        scanState = scanState,
        favoriteCurrencies = userPreferences.favoriteCurrencies,
        duplicatePrompt = pendingDuplicatePrompt,
        onDismiss = viewModel::dismissScanSheet,
        onImageSelected = { uri -> viewModel.analyzeReceiptImage(context, uri) },
        onStartManual = viewModel::startManualDraft,
        onSaveDraft = { draft, editingId, previewUri ->
            viewModel.saveExpense(draft, editingId, previewUri)
        },
        onConfirmDuplicateSave = viewModel::confirmSaveDespiteDuplicate,
        onDismissDuplicatePrompt = viewModel::dismissDuplicatePrompt
    )

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text(stringResource(R.string.sign_out_title)) },
            text = {
                Text(
                    if (session.isLocalTest) stringResource(R.string.sign_out_local_message)
                    else stringResource(R.string.sign_out_message)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        if (session.isLocalTest) {
                            onExitLocalTest()
                        } else {
                            signOutUser(credentialManager, scope)
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
