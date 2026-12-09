package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.NoOpNotificationDispatcher
import com.example.core.TicketFlowNotificationDispatcher
import com.example.data.model.CategoryBreakdown
import com.example.data.model.CurrencyCatalog
import com.example.data.model.CurrencySummary
import com.example.data.model.CurrencyTrendsData
import com.example.data.model.DuplicateMatch
import com.example.data.model.Expense
import com.example.data.model.ExpenseAnalyticsCalculator
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.example.data.model.ExpenseSummary
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.ExportFormat
import com.example.data.model.RecurringBillReminder
import com.example.data.model.RecurringReminderStatus
import com.example.data.preferences.InMemoryUserPreferencesStore
import com.example.data.preferences.NotificationSettings
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.UserPreferencesStore
import com.example.data.repository.AttachmentStorage
import com.example.data.repository.ExpenseStore
import com.example.data.repository.NoOpAttachmentStorage
import com.example.data.repository.ReceiptAiRepository
import com.example.ui.components.formatMonthLabel
import com.example.ui.components.formatReadableDate
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val TAG = "ExpensesViewModel"

sealed interface ExpensesUiState {
    data object Loading : ExpensesUiState
    data class Success(val expenses: List<Expense>) : ExpensesUiState
    data class Error(val message: String) : ExpensesUiState
}

enum class DeductibleFilter(val labelEs: String) {
    ALL("Todos"),
    DEDUCTIBLE_ONLY("Deducibles"),
    NON_DEDUCTIBLE_ONLY("No deducibles")
}

enum class ExpenseSortOrder(val labelEs: String) {
    DATE_DESC("Más recientes"),
    DATE_ASC("Más antiguos"),
    AMOUNT_DESC("Mayor importe"),
    AMOUNT_ASC("Menor importe")
}

data class ExpenseFilters(
    val selectedMonthKey: String = ALL_MONTHS_KEY,
    val selectedCategories: Set<ExpenseCategory> = emptySet(),
    val searchQuery: String = "",
    val deductibleFilter: DeductibleFilter = DeductibleFilter.ALL,
    val selectedCurrency: String? = null,
    val selectedSource: ExpenseSource? = null,
    val sortOrder: ExpenseSortOrder = ExpenseSortOrder.DATE_DESC
) {
    val selectedCategory: ExpenseCategory?
        get() = selectedCategories.singleOrNull()

    val onlyDeductible: Boolean
        get() = deductibleFilter == DeductibleFilter.DEDUCTIBLE_ONLY

    val activeFilterCount: Int
        get() = listOfNotNull(
            selectedMonthKey.takeIf { it != ALL_MONTHS_KEY },
            selectedCategories.takeIf { it.isNotEmpty() },
            searchQuery.trim().takeIf { it.isNotEmpty() },
            deductibleFilter.takeIf { it != DeductibleFilter.ALL },
            selectedCurrency?.takeIf { it.isNotBlank() },
            selectedSource
        ).size + if (sortOrder != ExpenseSortOrder.DATE_DESC) 1 else 0

    companion object {
        const val ALL_MONTHS_KEY = "ALL"
    }
}

sealed interface ScanUiState {
    data object Idle : ScanUiState
    data object PickingSource : ScanUiState
    data class Analyzing(val previewUri: Uri) : ScanUiState
    data class Reviewing(
        val draft: ExpenseDraftInput,
        val previewUri: Uri? = null,
        val editingExpenseId: String? = null
    ) : ScanUiState
    data class Saving(val previewUri: Uri? = null) : ScanUiState
    data class Error(val message: String, val previewUri: Uri? = null) : ScanUiState
}

data class MonthlySpendingLimitStatus(
    val monthKey: String = "",
    val currency: String = CurrencyCatalog.DEFAULT_CURRENCY_CODE,
    val spentAmount: Double = 0.0,
    val limitAmount: Double = UserPreferences.DEFAULT_MONTHLY_SPENDING_LIMIT,
    val otherCurrencyTotals: Map<String, Double> = emptyMap(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
) {
    val progress: Float
        get() = if (limitAmount > 0.0) (spentAmount / limitAmount).toFloat().coerceAtLeast(0f) else 0f

    val clampedProgress: Float
        get() = progress.coerceIn(0f, 1f)

    val percentageUsed: Int
        get() = if (limitAmount > 0.0) ((spentAmount / limitAmount) * 100.0).coerceAtLeast(0.0).roundToInt() else 0

    val remainingAmount: Double
        get() = (limitAmount - spentAmount).coerceAtLeast(0.0)

    val exceededAmount: Double
        get() = (spentAmount - limitAmount).coerceAtLeast(0.0)

    val isExceeded: Boolean
        get() = limitAmount > 0.0 && spentAmount > limitAmount

    val isWarning: Boolean
        get() = !isExceeded && progress >= 0.8f
}

private sealed interface CurrentMonthTotalsUiState {
    data object Loading : CurrentMonthTotalsUiState
    data class Success(val totalsByCurrency: Map<String, Double>) : CurrentMonthTotalsUiState
    data class Error(val message: String) : CurrentMonthTotalsUiState
}

data class DuplicateSavePrompt(
    val draft: ExpenseDraftInput,
    val editingExpenseId: String?,
    val previewUri: Uri?,
    val matches: List<DuplicateMatch>
)

data class DashboardViewData(
    val uiState: ExpensesUiState,
    val filteredExpenses: List<Expense>,
    val availableMonths: List<String>,
    val availableCurrencies: List<String> = emptyList(),
    val summary: ExpenseSummary,
    val filters: ExpenseFilters,
    val currentMonthKey: String = "",
    val currentMonthSummary: ExpenseSummary = ExpenseSummary(),
    val spendingLimitStatus: MonthlySpendingLimitStatus = MonthlySpendingLimitStatus(),
    val recurringReminders: List<RecurringBillReminder> = emptyList(),
    val currencyTrends: List<CurrencyTrendsData> = emptyList()
)

class ExpensesViewModel(
    private val repository: ExpenseStore,
    private val aiRepository: ReceiptAiRepository,
    private val currentUserId: String,
    private val preferencesStore: UserPreferencesStore = InMemoryUserPreferencesStore(),
    private val preferenceScopeKey: String = currentUserId,
    private val currentDateProvider: () -> Date = { Date() },
    private val attachmentStorage: AttachmentStorage = NoOpAttachmentStorage,
    private val notificationDispatcher: TicketFlowNotificationDispatcher = NoOpNotificationDispatcher
) : ViewModel() {

    private val _filters = MutableStateFlow(ExpenseFilters())
    val filters: StateFlow<ExpenseFilters> = _filters.asStateFlow()

    private val _scanState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val scanState: StateFlow<ScanUiState> = _scanState.asStateFlow()

    private val _selectedExpense = MutableStateFlow<Expense?>(null)
    val selectedExpense: StateFlow<Expense?> = _selectedExpense.asStateFlow()

    private val _pendingDuplicatePrompt = MutableStateFlow<DuplicateSavePrompt?>(null)
    val pendingDuplicatePrompt: StateFlow<DuplicateSavePrompt?> = _pendingDuplicatePrompt.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    val userPreferences: StateFlow<UserPreferences> = preferencesStore
        .observePreferences(preferenceScopeKey)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = preferencesStore.getPreferences(preferenceScopeKey)
        )

    val pendingSyncCount: StateFlow<Int> = repository.observePendingSyncCount(currentUserId)
        .catch { error ->
            if (error is CancellationException) throw error
            emit(0)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = 0
        )

    private val activeMonthKey: String = SimpleDateFormat("yyyy-MM", Locale.US).format(currentDateProvider())

    private val currentMonthTotalsStream: StateFlow<CurrentMonthTotalsUiState> = repository
        .observeCurrentMonthTotals(currentUserId, activeMonthKey)
        .map<Map<String, Double>, CurrentMonthTotalsUiState> { CurrentMonthTotalsUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing current month totals from Firestore", rootError)
            emit(
                CurrentMonthTotalsUiState.Error(
                    rootError.localizedMessage ?: "No se pudo calcular el gasto mensual desde Firestore."
                )
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = CurrentMonthTotalsUiState.Loading
        )

    private val expensesStream: StateFlow<ExpensesUiState> = repository.observeExpenses(currentUserId)
        .map<List<Expense>, ExpensesUiState> { ExpensesUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing expenses", rootError)
            emit(ExpensesUiState.Error(rootError.localizedMessage ?: "No se pudieron cargar tus gastos."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = ExpensesUiState.Loading
        )

    val viewData: StateFlow<DashboardViewData> = combine(
        expensesStream,
        _filters,
        currentMonthTotalsStream,
        userPreferences
    ) { state, activeFilters, monthTotalsState, prefs ->
        val all = (state as? ExpensesUiState.Success)?.expenses.orEmpty()
        val availableMonths = all.mapNotNull { it.monthKey.takeIf { mk -> mk.length == 7 } }
            .distinct()
            .sortedDescending()
        val availableCurrencies = all.map {
            CurrencyCatalog.normalizeCode(it.currency).ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
        }.distinct().sorted()

        val filteredUnsorted = all.filter { expense ->
            val matchesMonth = activeFilters.selectedMonthKey == ExpenseFilters.ALL_MONTHS_KEY ||
                expense.monthKey == activeFilters.selectedMonthKey
            val matchesCat = activeFilters.selectedCategories.isEmpty() ||
                expense.parsedCategory in activeFilters.selectedCategories
            val matchesDeductible = when (activeFilters.deductibleFilter) {
                DeductibleFilter.ALL -> true
                DeductibleFilter.DEDUCTIBLE_ONLY -> expense.deductible
                DeductibleFilter.NON_DEDUCTIBLE_ONLY -> !expense.deductible
            }
            val normalizedExpenseCurrency = CurrencyCatalog.normalizeCode(expense.currency)
                .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
            val matchesCurrency = activeFilters.selectedCurrency.isNullOrBlank() ||
                normalizedExpenseCurrency.equals(activeFilters.selectedCurrency, ignoreCase = true)
            val matchesSource = activeFilters.selectedSource == null ||
                expense.parsedSource == activeFilters.selectedSource
            val query = activeFilters.searchQuery.trim()
            val matchesQuery = query.isEmpty() ||
                expense.merchantName.contains(query, ignoreCase = true) ||
                matchesDateQuery(expense.receiptDate, expense.monthKey, query) ||
                (expense.projectTag?.contains(query, ignoreCase = true) == true) ||
                (expense.notes?.contains(query, ignoreCase = true) == true) ||
                expense.parsedCategory.labelEs.contains(query, ignoreCase = true) ||
                (expense.parsedCategory.examplesEs?.contains(query, ignoreCase = true) == true) ||
                normalizedExpenseCurrency.contains(query, ignoreCase = true)
            matchesMonth && matchesCat && matchesDeductible && matchesCurrency && matchesSource && matchesQuery
        }

        val filtered = when (activeFilters.sortOrder) {
            ExpenseSortOrder.DATE_DESC -> filteredUnsorted.sortedByDescending { it.receiptDate }
            ExpenseSortOrder.DATE_ASC -> filteredUnsorted.sortedBy { it.receiptDate }
            ExpenseSortOrder.AMOUNT_DESC -> filteredUnsorted.sortedByDescending { it.totalAmount }
            ExpenseSortOrder.AMOUNT_ASC -> filteredUnsorted.sortedBy { it.totalAmount }
        }

        val currentMonthKey = activeMonthKey
        val currentMonthSummary = buildSummary(all.filter { it.monthKey == currentMonthKey })
        val summary = buildSummary(filtered)

        val trackedCurrency = CurrencyCatalog.normalizeCode(prefs.defaultCurrency)
            .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
        val spendingLimitStatus = when (monthTotalsState) {
            CurrentMonthTotalsUiState.Loading -> MonthlySpendingLimitStatus(
                monthKey = currentMonthKey,
                currency = trackedCurrency,
                spentAmount = 0.0,
                limitAmount = prefs.monthlySpendingLimit,
                isLoading = true
            )
            is CurrentMonthTotalsUiState.Error -> MonthlySpendingLimitStatus(
                monthKey = currentMonthKey,
                currency = trackedCurrency,
                spentAmount = 0.0,
                limitAmount = prefs.monthlySpendingLimit,
                isLoading = false,
                errorMessage = monthTotalsState.message
            )
            is CurrentMonthTotalsUiState.Success -> {
                val spent = monthTotalsState.totalsByCurrency[trackedCurrency] ?: 0.0
                val others = monthTotalsState.totalsByCurrency.filter { (code, amount) ->
                    code != trackedCurrency && amount > 0.0
                }
                MonthlySpendingLimitStatus(
                    monthKey = currentMonthKey,
                    currency = trackedCurrency,
                    spentAmount = spent,
                    limitAmount = prefs.monthlySpendingLimit,
                    otherCurrencyTotals = others,
                    isLoading = false,
                    errorMessage = null
                )
            }
        }

        val referenceDate = currentDateProvider()
        val recurringReminders = ExpenseAnalyticsCalculator.buildRecurringReminders(
            expenses = all,
            referenceDate = referenceDate
        )
        val currencyTrends = ExpenseAnalyticsCalculator.buildCurrencyTrends(
            expenses = all,
            referenceDate = referenceDate,
            preferredCurrency = trackedCurrency,
            monthsCount = 6
        )

        DashboardViewData(
            uiState = state,
            filteredExpenses = filtered,
            availableMonths = availableMonths,
            availableCurrencies = availableCurrencies,
            summary = summary,
            filters = activeFilters,
            currentMonthKey = currentMonthKey,
            currentMonthSummary = currentMonthSummary,
            spendingLimitStatus = spendingLimitStatus,
            recurringReminders = recurringReminders,
            currencyTrends = currencyTrends
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = DashboardViewData(
            uiState = ExpensesUiState.Loading,
            filteredExpenses = emptyList(),
            availableMonths = emptyList(),
            availableCurrencies = emptyList(),
            summary = ExpenseSummary(),
            filters = ExpenseFilters(),
            currentMonthKey = activeMonthKey,
            currentMonthSummary = ExpenseSummary(),
            spendingLimitStatus = MonthlySpendingLimitStatus(
                monthKey = activeMonthKey,
                currency = userPreferences.value.defaultCurrency,
                limitAmount = userPreferences.value.monthlySpendingLimit,
                isLoading = true
            )
        )
    )

    fun syncPendingNow(silent: Boolean = false) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val result = repository.syncPending(currentUserId)
                if (!silent) {
                    result.fold(
                        onSuccess = { synced ->
                            if (synced > 0) {
                                _events.tryEmit("$synced ${if (synced == 1) "gasto sincronizado" else "gastos sincronizados"} con Firestore")
                            } else {
                                _events.tryEmit("Todo está sincronizado")
                            }
                        },
                        onFailure = { error ->
                            _events.tryEmit(error.localizedMessage ?: "Sin conexión: los datos siguen seguros en Room.")
                        }
                    )
                }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun setMonthFilter(monthKey: String) {
        _filters.value = _filters.value.copy(selectedMonthKey = monthKey)
    }

    fun toggleCategoryFilter(category: ExpenseCategory?) {
        if (category == null) {
            _filters.value = _filters.value.copy(selectedCategories = emptySet())
            return
        }
        val current = _filters.value.selectedCategories
        val next = if (category in current) current - category else current + category
        _filters.value = _filters.value.copy(selectedCategories = next)
    }

    fun setCategoryFilters(categories: Set<ExpenseCategory>) {
        _filters.value = _filters.value.copy(selectedCategories = categories)
    }

    fun setSearchQuery(query: String) {
        _filters.value = _filters.value.copy(searchQuery = query)
    }

    fun toggleOnlyDeductible() {
        val next = if (_filters.value.deductibleFilter == DeductibleFilter.DEDUCTIBLE_ONLY) {
            DeductibleFilter.ALL
        } else {
            DeductibleFilter.DEDUCTIBLE_ONLY
        }
        _filters.value = _filters.value.copy(deductibleFilter = next)
    }

    fun setDeductibleFilter(filter: DeductibleFilter) {
        _filters.value = _filters.value.copy(deductibleFilter = filter)
    }

    fun setCurrencyFilter(currencyCode: String?) {
        val normalized = currencyCode?.let(CurrencyCatalog::normalizeCode)?.takeIf { it.isNotBlank() }
        val next = if (_filters.value.selectedCurrency == normalized) null else normalized
        _filters.value = _filters.value.copy(selectedCurrency = next)
    }

    fun setSourceFilter(source: ExpenseSource?) {
        val next = if (_filters.value.selectedSource == source) null else source
        _filters.value = _filters.value.copy(selectedSource = next)
    }

    fun setSortOrder(order: ExpenseSortOrder) {
        _filters.value = _filters.value.copy(sortOrder = order)
    }

    fun clearAllFilters() {
        _filters.value = ExpenseFilters()
    }

    fun selectExpense(expense: Expense?) {
        _selectedExpense.value = expense
    }

    fun openScanPicker() {
        _pendingDuplicatePrompt.value = null
        _scanState.value = ScanUiState.PickingSource
    }

    fun dismissScanSheet() {
        _pendingDuplicatePrompt.value = null
        _scanState.value = ScanUiState.Idle
    }

    fun setDefaultCurrency(currencyCode: String) {
        viewModelScope.launch {
            preferencesStore.setDefaultCurrency(preferenceScopeKey, currencyCode)
        }
    }

    fun toggleFavoriteCurrency(currencyCode: String) {
        viewModelScope.launch {
            preferencesStore.toggleFavoriteCurrency(preferenceScopeKey, currencyCode)
        }
    }

    fun setPreferredExportFormat(format: ExportFormat) {
        viewModelScope.launch {
            preferencesStore.setPreferredExportFormat(preferenceScopeKey, format)
        }
    }

    fun setMonthlySpendingLimit(limit: Double) {
        if (!limit.isFinite() || limit <= 0.0 || limit > UserPreferences.MAX_MONTHLY_SPENDING_LIMIT) {
            _events.tryEmit("Ingresa un límite mensual válido mayor a 0.")
            return
        }
        viewModelScope.launch {
            preferencesStore.setMonthlySpendingLimit(preferenceScopeKey, limit)
            _events.tryEmit("Límite mensual actualizado")
        }
    }

    fun updateNotificationSettings(transform: (NotificationSettings) -> NotificationSettings) {
        viewModelScope.launch {
            preferencesStore.updateNotificationSettings(preferenceScopeKey, transform)
        }
    }

    fun emitNotificationMessage(message: String) {
        _events.tryEmit(message)
    }

    fun evaluateNotificationsIfReady(
        data: DashboardViewData,
        settings: NotificationSettings
    ) {
        if (data.uiState !is ExpensesUiState.Success) return
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(currentDateProvider())
        notificationDispatcher.evaluateAndDispatch(
            scopeKey = preferenceScopeKey,
            settings = settings,
            reminders = data.recurringReminders,
            spendingLimitStatus = data.spendingLimitStatus,
            todayIso = todayIso
        )
    }

    fun resetPreferences() {
        viewModelScope.launch {
            preferencesStore.resetPreferences(preferenceScopeKey)
            _events.tryEmit("Preferencias restablecidas")
        }
    }

    fun startManualDraft() {
        _pendingDuplicatePrompt.value = null
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(currentDateProvider())
        val preferredCurrency = preferencesStore.getPreferences(preferenceScopeKey)
            .defaultCurrency
            .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
        _scanState.value = ScanUiState.Reviewing(
            draft = ExpenseDraftInput(
                merchantName = "",
                totalAmount = 0.0,
                taxAmount = 0.0,
                subtotalAmount = 0.0,
                currency = preferredCurrency,
                category = ExpenseCategory.OTHER,
                receiptDate = today,
                projectTag = "",
                deductible = true,
                notes = "",
                lineItemsSummary = emptyList(),
                source = ExpenseSource.MANUAL
            )
        )
    }

    fun startEditing(expense: Expense) {
        _pendingDuplicatePrompt.value = null
        _selectedExpense.value = null
        val existingUri = expense.attachmentUri?.let { raw ->
            runCatching { Uri.parse(raw) }.getOrNull()
        }
        _scanState.value = ScanUiState.Reviewing(
            draft = ExpenseDraftInput(
                merchantName = expense.merchantName,
                totalAmount = expense.totalAmount,
                taxAmount = expense.taxAmount,
                subtotalAmount = expense.subtotalAmount,
                currency = expense.currency,
                category = expense.parsedCategory,
                receiptDate = expense.receiptDate,
                projectTag = expense.projectTag.orEmpty(),
                deductible = expense.deductible,
                notes = expense.notes.orEmpty(),
                lineItemsSummary = expense.lineItemsSummary,
                source = expense.parsedSource,
                recurring = expense.recurring,
                dueDayOfMonth = expense.dueDayOfMonth,
                attachmentUri = expense.attachmentUri,
                attachmentMimeType = expense.attachmentMimeType
            ),
            previewUri = existingUri,
            editingExpenseId = expense.id
        )
    }

    fun openRecurringReminderInForm(reminder: RecurringBillReminder) {
        _pendingDuplicatePrompt.value = null
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(currentDateProvider())
        val template = reminder.templateExpense
        _scanState.value = ScanUiState.Reviewing(
            draft = ExpenseDraftInput(
                merchantName = template.merchantName,
                totalAmount = template.totalAmount,
                taxAmount = template.taxAmount,
                subtotalAmount = template.subtotalAmount,
                currency = reminder.currency,
                category = reminder.category,
                receiptDate = today,
                projectTag = template.projectTag.orEmpty(),
                deductible = template.deductible,
                notes = template.notes.orEmpty(),
                lineItemsSummary = template.lineItemsSummary,
                source = ExpenseSource.MANUAL,
                confidenceNote = "Plantilla recurrente (vencimiento día ${reminder.dueDayOfMonth}). Verifica el importe del mes.",
                recurring = true,
                dueDayOfMonth = reminder.dueDayOfMonth
            ),
            previewUri = null,
            editingExpenseId = null
        )
    }

    fun quickRegisterRecurringReminder(reminder: RecurringBillReminder) {
        if (reminder.status == RecurringReminderStatus.REGISTERED_THIS_MONTH) {
            _events.tryEmit("Este gasto recurrente ya está registrado este mes.")
            return
        }
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(currentDateProvider())
        val template = reminder.templateExpense
        val draft = ExpenseDraftInput(
            merchantName = template.merchantName,
            totalAmount = template.totalAmount,
            taxAmount = template.taxAmount,
            subtotalAmount = template.subtotalAmount,
            currency = reminder.currency,
            category = reminder.category,
            receiptDate = today,
            projectTag = template.projectTag.orEmpty(),
            deductible = template.deductible,
            notes = template.notes.orEmpty(),
            lineItemsSummary = template.lineItemsSummary,
            source = ExpenseSource.MANUAL,
            recurring = true,
            dueDayOfMonth = reminder.dueDayOfMonth
        )
        saveExpense(
            draft = draft,
            editingExpenseId = null,
            previewUri = null,
            bypassDuplicateCheck = false
        )
    }

    fun analyzeReceiptImage(context: Context, imageUri: Uri) {
        _pendingDuplicatePrompt.value = null
        val appContext = context.applicationContext
        viewModelScope.launch {
            _scanState.value = ScanUiState.Analyzing(imageUri)
            val result = aiRepository.analyzeReceipt(appContext, imageUri)
            result.fold(
                onSuccess = { draft ->
                    val mime = if (ReceiptAiRepository.isPdfUri(appContext, imageUri)) {
                        "application/pdf"
                    } else {
                        runCatching { appContext.contentResolver.getType(imageUri) }.getOrNull() ?: "image/jpeg"
                    }
                    _scanState.value = ScanUiState.Reviewing(
                        draft = draft.copy(
                            attachmentUri = imageUri.toString(),
                            attachmentMimeType = mime
                        ),
                        previewUri = imageUri,
                        editingExpenseId = null
                    )
                },
                onFailure = { error ->
                    _scanState.value = ScanUiState.Error(
                        message = error.localizedMessage ?: "No se pudo analizar el recibo con IA.",
                        previewUri = imageUri
                    )
                }
            )
        }
    }

    fun saveExpense(
        draft: ExpenseDraftInput,
        editingExpenseId: String?,
        previewUri: Uri?,
        bypassDuplicateCheck: Boolean = false
    ) {
        val currentExpenses = (expensesStream.value as? ExpensesUiState.Success)?.expenses.orEmpty()
        if (!bypassDuplicateCheck) {
            val matches = ExpenseAnalyticsCalculator.findPotentialDuplicates(
                draft = draft,
                existingExpenses = currentExpenses,
                excludeExpenseId = editingExpenseId
            )
            if (matches.isNotEmpty()) {
                _pendingDuplicatePrompt.value = DuplicateSavePrompt(
                    draft = draft,
                    editingExpenseId = editingExpenseId,
                    previewUri = previewUri,
                    matches = matches
                )
                return
            }
        }

        _pendingDuplicatePrompt.value = null
        viewModelScope.launch {
            _scanState.value = ScanUiState.Saving(previewUri)

            val previousAttachmentUri = editingExpenseId?.let { id ->
                currentExpenses.firstOrNull { it.id == id }?.attachmentUri
            }
            val requestedUri = draft.attachmentUri?.takeIf { it.isNotBlank() }
                ?: previewUri?.toString()?.takeIf { it.isNotBlank() }
            val persisted = if (requestedUri != null) {
                attachmentStorage.persistAttachment(requestedUri, draft.attachmentMimeType)
            } else {
                null
            }
            val draftToSave = draft.copy(
                attachmentUri = persisted?.uriString ?: requestedUri,
                attachmentMimeType = persisted?.mimeType ?: draft.attachmentMimeType
            )

            val result = if (editingExpenseId == null) {
                repository.addExpense(currentUserId, draftToSave).map { Unit }
            } else {
                repository.updateExpense(currentUserId, editingExpenseId, draftToSave)
            }
            result.fold(
                onSuccess = {
                    if (!previousAttachmentUri.isNullOrBlank() && previousAttachmentUri != draftToSave.attachmentUri) {
                        attachmentStorage.deleteManagedAttachment(previousAttachmentUri)
                    }
                    _scanState.value = ScanUiState.Idle
                    val msg = if (editingExpenseId == null) {
                        "Gasto guardado"
                    } else {
                        "Gasto actualizado"
                    }
                    _events.tryEmit(msg)
                },
                onFailure = { error ->
                    _scanState.value = ScanUiState.Reviewing(
                        draft = draft,
                        previewUri = previewUri,
                        editingExpenseId = editingExpenseId
                    )
                    _events.tryEmit(error.localizedMessage ?: "Error al guardar el gasto.")
                }
            )
        }
    }

    fun confirmSaveDespiteDuplicate() {
        val pending = _pendingDuplicatePrompt.value ?: return
        _pendingDuplicatePrompt.value = null
        saveExpense(
            draft = pending.draft,
            editingExpenseId = pending.editingExpenseId,
            previewUri = pending.previewUri,
            bypassDuplicateCheck = true
        )
    }

    fun dismissDuplicatePrompt() {
        _pendingDuplicatePrompt.value = null
    }

    fun deleteExpense(expenseId: String) {
        viewModelScope.launch {
            val currentExpenses = (expensesStream.value as? ExpensesUiState.Success)?.expenses.orEmpty()
            val attachmentToDelete = currentExpenses.firstOrNull { it.id == expenseId }?.attachmentUri
            val result = repository.deleteExpense(currentUserId, expenseId)
            result.fold(
                onSuccess = {
                    if (!attachmentToDelete.isNullOrBlank()) {
                        attachmentStorage.deleteManagedAttachment(attachmentToDelete)
                    }
                    if (_selectedExpense.value?.id == expenseId) {
                        _selectedExpense.value = null
                    }
                    _events.tryEmit("Gasto eliminado")
                },
                onFailure = { error ->
                    _events.tryEmit(error.localizedMessage ?: "No se pudo eliminar el gasto.")
                }
            )
        }
    }

    fun exportCsv(context: Context, onReady: (Uri) -> Unit) {
        exportExpenses(context, ExportFormat.CSV) { uri, _ -> onReady(uri) }
    }

    fun exportExpenses(
        context: Context,
        format: ExportFormat,
        reportTitle: String = "Reporte Contable",
        onReady: (Uri, ExportFormat) -> Unit
    ) {
        val currentData = viewData.value
        if (currentData.filteredExpenses.isEmpty()) {
            _events.tryEmit("No hay gastos en el filtro actual para exportar.")
            return
        }
        viewModelScope.launch {
            val label = buildFileLabel(currentData.filters)
            val snapshot = buildFilterSnapshot(currentData.filters, reportTitle)
            val result = when (format) {
                ExportFormat.CSV -> repository.exportExpensesToCsv(
                    context = context,
                    expenses = currentData.filteredExpenses,
                    fileLabel = label
                )
                ExportFormat.PDF -> repository.exportExpensesToPdf(
                    context = context,
                    expenses = currentData.filteredExpenses,
                    summary = currentData.summary,
                    filters = snapshot,
                    fileLabel = label
                )
            }
            result.fold(
                onSuccess = { uri -> onReady(uri, format) },
                onFailure = { error ->
                    val fallbackMsg = if (format == ExportFormat.PDF) {
                        "Error al generar el PDF."
                    } else {
                        "Error al generar el CSV."
                    }
                    _events.tryEmit(error.localizedMessage ?: fallbackMsg)
                }
            )
        }
    }

    fun saveReportLocally(
        context: Context,
        targetUri: Uri,
        format: ExportFormat,
        reportTitle: String = "Reporte Contable"
    ) {
        val currentData = viewData.value
        if (currentData.filteredExpenses.isEmpty()) {
            _events.tryEmit("No hay gastos en el filtro actual para guardar.")
            return
        }
        viewModelScope.launch {
            val snapshot = buildFilterSnapshot(currentData.filters, reportTitle)
            val result = repository.saveReportToLocalUri(
                context = context,
                targetUri = targetUri,
                format = format,
                expenses = currentData.filteredExpenses,
                summary = currentData.summary,
                filters = snapshot
            )
            result.fold(
                onSuccess = {
                    _events.tryEmit("Reporte ${format.label} guardado en el dispositivo")
                },
                onFailure = { error ->
                    _events.tryEmit(error.localizedMessage ?: "No se pudo guardar el reporte localmente.")
                }
            )
        }
    }

    fun suggestedReportFileName(format: ExportFormat): String {
        val label = buildFileLabel(viewData.value.filters)
        return "ticketflow_gastos_${label}.${format.extension}"
    }

    fun currentExportFilterSnapshot(reportTitle: String = "Reporte Contable"): ExportFilterSnapshot {
        return buildFilterSnapshot(viewData.value.filters, reportTitle)
    }

    private fun buildFileLabel(filters: ExpenseFilters): String {
        return if (filters.selectedMonthKey == ExpenseFilters.ALL_MONTHS_KEY) {
            "completo"
        } else {
            filters.selectedMonthKey
        }.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "todos" }
    }

    private fun buildFilterSnapshot(
        filters: ExpenseFilters,
        reportTitle: String
    ): ExportFilterSnapshot {
        val categoryLabel = if (filters.selectedCategories.isEmpty()) {
            null
        } else {
            filters.selectedCategories.joinToString(", ") { it.labelEs }
        }
        val sourceLabel = when (filters.selectedSource) {
            ExpenseSource.AI_SCAN -> "Escaneo IA"
            ExpenseSource.MANUAL -> "Manual"
            null -> null
        }
        val sortLabel = if (filters.sortOrder != ExpenseSortOrder.DATE_DESC) {
            filters.sortOrder.labelEs
        } else {
            null
        }
        return ExportFilterSnapshot(
            periodLabel = formatMonthLabel(filters.selectedMonthKey),
            categoryLabel = categoryLabel,
            searchQuery = filters.searchQuery,
            onlyDeductible = filters.onlyDeductible,
            reportTitle = reportTitle.trim().ifBlank { "Reporte Contable" },
            deductibleLabel = filters.deductibleFilter.labelEs,
            currencyLabel = filters.selectedCurrency,
            sourceLabel = sourceLabel,
            sortLabel = sortLabel
        )
    }

    private fun buildSummary(expenses: List<Expense>): ExpenseSummary {
        if (expenses.isEmpty()) return ExpenseSummary()

        val currencySummaries = expenses
            .groupBy { expense ->
                CurrencyCatalog.normalizeCode(expense.currency)
                    .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
            }
            .map { (currency, groupExpenses) ->
                val total = roundTwo(groupExpenses.sumOf { it.totalAmount })
                val tax = roundTwo(groupExpenses.sumOf { it.taxAmount })
                val deductibleTotal = roundTwo(
                    groupExpenses.filter { it.deductible }.sumOf { it.totalAmount }
                )
                val nonDeductibleTotal = roundTwo((total - deductibleTotal).coerceAtLeast(0.0))
                val deductibleRatio = if (total > 0.0) {
                    (deductibleTotal / total).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }

                val byCategory = groupExpenses.groupBy { it.parsedCategory }
                    .map { (cat, list) ->
                        val catTotal = roundTwo(list.sumOf { it.totalAmount })
                        val fraction = if (total > 0.0) {
                            (catTotal / total).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        CategoryBreakdown(
                            category = cat,
                            currency = currency,
                            totalAmount = catTotal,
                            count = list.size,
                            fraction = fraction
                        )
                    }
                    .sortedWith(
                        compareByDescending<CategoryBreakdown> { it.totalAmount }
                            .thenBy { it.category.name }
                    )

                CurrencySummary(
                    currency = currency,
                    totalSpent = total,
                    totalTax = tax,
                    deductibleTotal = deductibleTotal,
                    nonDeductibleTotal = nonDeductibleTotal,
                    deductibleRatio = deductibleRatio,
                    receiptCount = groupExpenses.size,
                    categories = byCategory
                )
            }
            .sortedWith(
                compareByDescending<CurrencySummary> { it.receiptCount }
                    .thenByDescending { it.totalSpent }
                    .thenBy { it.currency }
            )

        return ExpenseSummary(
            receiptCount = expenses.size,
            currencySummaries = currencySummaries
        )
    }

    private fun matchesDateQuery(receiptDate: String, monthKey: String, query: String): Boolean {
        if (receiptDate.contains(query, ignoreCase = true)) return true
        if (monthKey.isNotBlank() && (monthKey.contains(query, ignoreCase = true) ||
                formatMonthLabel(monthKey).contains(query, ignoreCase = true))
        ) {
            return true
        }
        val parts = receiptDate.split("-")
        if (parts.size == 3) {
            val year = parts[0]
            val month = parts[1]
            val day = parts[2]
            val slashDate = "$day/$month/$year"
            val dashDate = "$day-$month-$year"
            val unpaddedSlash = "${day.toIntOrNull() ?: day}/${month.toIntOrNull() ?: month}/$year"
            if (slashDate.contains(query, ignoreCase = true) ||
                dashDate.contains(query, ignoreCase = true) ||
                unpaddedSlash.contains(query, ignoreCase = true)
            ) {
                return true
            }
        }
        return formatReadableDate(receiptDate).contains(query, ignoreCase = true)
    }

    private fun roundTwo(value: Double): Double =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
}
