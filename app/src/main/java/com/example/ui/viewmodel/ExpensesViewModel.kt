package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.CategoryBreakdown
import com.example.data.model.CurrencyCatalog
import com.example.data.model.CurrencySummary
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.model.ExpenseSource
import com.example.data.model.ExpenseSummary
import com.example.data.model.ExportFilterSnapshot
import com.example.data.model.ExportFormat
import com.example.data.preferences.InMemoryUserPreferencesStore
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.UserPreferencesStore
import com.example.data.repository.ExpenseStore
import com.example.data.repository.ReceiptAiRepository
import com.example.ui.components.formatMonthLabel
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

private const val TAG = "ExpensesViewModel"

sealed interface ExpensesUiState {
    data object Loading : ExpensesUiState
    data class Success(val expenses: List<Expense>) : ExpensesUiState
    data class Error(val message: String) : ExpensesUiState
}

data class ExpenseFilters(
    val selectedMonthKey: String = ALL_MONTHS_KEY,
    val selectedCategory: ExpenseCategory? = null,
    val searchQuery: String = "",
    val onlyDeductible: Boolean = false
) {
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

data class DashboardViewData(
    val uiState: ExpensesUiState,
    val filteredExpenses: List<Expense>,
    val availableMonths: List<String>,
    val summary: ExpenseSummary,
    val filters: ExpenseFilters,
    val currentMonthKey: String = "",
    val currentMonthSummary: ExpenseSummary = ExpenseSummary()
)

class ExpensesViewModel(
    private val repository: ExpenseStore,
    private val aiRepository: ReceiptAiRepository,
    private val currentUserId: String,
    private val preferencesStore: UserPreferencesStore = InMemoryUserPreferencesStore(),
    private val preferenceScopeKey: String = currentUserId,
    private val currentDateProvider: () -> Date = { Date() }
) : ViewModel() {

    private val _filters = MutableStateFlow(ExpenseFilters())
    val filters: StateFlow<ExpenseFilters> = _filters.asStateFlow()

    private val _scanState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val scanState: StateFlow<ScanUiState> = _scanState.asStateFlow()

    private val _selectedExpense = MutableStateFlow<Expense?>(null)
    val selectedExpense: StateFlow<Expense?> = _selectedExpense.asStateFlow()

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

    val viewData: StateFlow<DashboardViewData> = combine(expensesStream, _filters) { state, activeFilters ->
        val all = (state as? ExpensesUiState.Success)?.expenses.orEmpty()
        val availableMonths = all.mapNotNull { it.monthKey.takeIf { mk -> mk.length == 7 } }
            .distinct()
            .sortedDescending()

        val filtered = all.filter { expense ->
            val matchesMonth = activeFilters.selectedMonthKey == ExpenseFilters.ALL_MONTHS_KEY ||
                expense.monthKey == activeFilters.selectedMonthKey
            val matchesCat = activeFilters.selectedCategory == null ||
                expense.parsedCategory == activeFilters.selectedCategory
            val matchesDeductible = !activeFilters.onlyDeductible || expense.deductible
            val query = activeFilters.searchQuery.trim()
            val matchesQuery = query.isEmpty() ||
                expense.merchantName.contains(query, ignoreCase = true) ||
                (expense.projectTag?.contains(query, ignoreCase = true) == true) ||
                (expense.notes?.contains(query, ignoreCase = true) == true) ||
                expense.parsedCategory.labelEs.contains(query, ignoreCase = true)
            matchesMonth && matchesCat && matchesDeductible && matchesQuery
        }

        val currentMonthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(currentDateProvider())
        val currentMonthSummary = buildSummary(all.filter { it.monthKey == currentMonthKey })
        val summary = buildSummary(filtered)
        DashboardViewData(
            uiState = state,
            filteredExpenses = filtered,
            availableMonths = availableMonths,
            summary = summary,
            filters = activeFilters,
            currentMonthKey = currentMonthKey,
            currentMonthSummary = currentMonthSummary
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = DashboardViewData(
            uiState = ExpensesUiState.Loading,
            filteredExpenses = emptyList(),
            availableMonths = emptyList(),
            summary = ExpenseSummary(),
            filters = ExpenseFilters(),
            currentMonthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(currentDateProvider()),
            currentMonthSummary = ExpenseSummary()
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
        val current = _filters.value.selectedCategory
        _filters.value = _filters.value.copy(
            selectedCategory = if (current == category) null else category
        )
    }

    fun setSearchQuery(query: String) {
        _filters.value = _filters.value.copy(searchQuery = query)
    }

    fun toggleOnlyDeductible() {
        _filters.value = _filters.value.copy(onlyDeductible = !_filters.value.onlyDeductible)
    }

    fun clearAllFilters() {
        _filters.value = ExpenseFilters()
    }

    fun selectExpense(expense: Expense?) {
        _selectedExpense.value = expense
    }

    fun openScanPicker() {
        _scanState.value = ScanUiState.PickingSource
    }

    fun dismissScanSheet() {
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

    fun resetPreferences() {
        viewModelScope.launch {
            preferencesStore.resetPreferences(preferenceScopeKey)
            _events.tryEmit("Preferencias restablecidas")
        }
    }

    fun startManualDraft() {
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
                category = ExpenseCategory.MATERIALS,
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
        _selectedExpense.value = null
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
                source = expense.parsedSource
            ),
            previewUri = null,
            editingExpenseId = expense.id
        )
    }

    fun analyzeReceiptImage(context: Context, imageUri: Uri) {
        viewModelScope.launch {
            _scanState.value = ScanUiState.Analyzing(imageUri)
            val result = aiRepository.analyzeReceipt(context, imageUri)
            result.fold(
                onSuccess = { draft ->
                    _scanState.value = ScanUiState.Reviewing(
                        draft = draft,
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

    fun saveExpense(draft: ExpenseDraftInput, editingExpenseId: String?, previewUri: Uri?) {
        viewModelScope.launch {
            _scanState.value = ScanUiState.Saving(previewUri)
            val result = if (editingExpenseId == null) {
                repository.addExpense(currentUserId, draft).map { Unit }
            } else {
                repository.updateExpense(currentUserId, editingExpenseId, draft)
            }
            result.fold(
                onSuccess = {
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

    fun deleteExpense(expenseId: String) {
        viewModelScope.launch {
            val result = repository.deleteExpense(currentUserId, expenseId)
            result.fold(
                onSuccess = {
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
        onReady: (Uri, ExportFormat) -> Unit
    ) {
        val currentData = viewData.value
        if (currentData.filteredExpenses.isEmpty()) {
            _events.tryEmit("No hay gastos en el filtro actual para exportar.")
            return
        }
        viewModelScope.launch {
            val label = if (currentData.filters.selectedMonthKey == ExpenseFilters.ALL_MONTHS_KEY) {
                "completo"
            } else {
                currentData.filters.selectedMonthKey
            }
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
                    filters = ExportFilterSnapshot(
                        periodLabel = formatMonthLabel(currentData.filters.selectedMonthKey),
                        categoryLabel = currentData.filters.selectedCategory?.labelEs,
                        searchQuery = currentData.filters.searchQuery,
                        onlyDeductible = currentData.filters.onlyDeductible
                    ),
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

    private fun roundTwo(value: Double): Double =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
}
