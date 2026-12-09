package com.example.data.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

enum class RecurringReminderStatus(val labelEs: String) {
    OVERDUE("Vencido"),
    DUE_SOON("Por vencer"),
    UPCOMING("Próximo"),
    REGISTERED_THIS_MONTH("Registrado este mes")
}

data class RecurringBillReminder(
    val templateExpense: Expense,
    val merchantName: String,
    val category: ExpenseCategory,
    val currency: String,
    val estimatedAmount: Double,
    val taxAmount: Double,
    val subtotalAmount: Double,
    val dueDayOfMonth: Int,
    val effectiveDueDayThisMonth: Int,
    val dueDateIsoThisMonth: String,
    val daysUntilDue: Int,
    val status: RecurringReminderStatus,
    val registeredExpenseIdThisMonth: String? = null
) {
    val isPendingAction: Boolean
        get() = status != RecurringReminderStatus.REGISTERED_THIS_MONTH
}

data class CategoryDeltaHighlight(
    val category: ExpenseCategory,
    val currentAmount: Double,
    val previousAmount: Double,
    val deltaAmount: Double,
    val deltaPercentage: Double?
)

data class MonthlyComparisonSummary(
    val currency: String,
    val currentMonthKey: String,
    val previousMonthKey: String,
    val currentMonthTotal: Double,
    val previousMonthTotal: Double,
    val deltaAmount: Double,
    val deltaPercentage: Double?,
    val currentReceiptCount: Int,
    val previousReceiptCount: Int,
    val topCategoryDelta: CategoryDeltaHighlight? = null
)

data class MonthlyTrendPoint(
    val monthKey: String,
    val shortLabel: String,
    val totalAmount: Double,
    val receiptCount: Int
)

data class CurrencyTrendsData(
    val currency: String,
    val comparison: MonthlyComparisonSummary,
    val lastSixMonths: List<MonthlyTrendPoint>
)

data class DuplicateMatch(
    val existingExpense: Expense,
    val reasonEs: String,
    val confidenceScore: Int
)

object ExpenseAnalyticsCalculator {

    private val shortMonthLabelsEs = arrayOf(
        "Ene", "Feb", "Mar", "Abr", "May", "Jun",
        "Jul", "Ago", "Sep", "Oct", "Nov", "Dic"
    )

    fun normalizeMerchant(name: String): String {
        val decomposed = Normalizer.normalize(name.trim().lowercase(Locale.US), Normalizer.Form.NFD)
        val noDiacritics = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return noDiacritics
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun buildRecurringReminders(
        expenses: List<Expense>,
        referenceDate: Date
    ): List<RecurringBillReminder> {
        val recurringExpenses = expenses.filter { it.recurring }
        if (recurringExpenses.isEmpty()) return emptyList()

        val cal = Calendar.getInstance().apply { time = referenceDate }
        val year = cal.get(Calendar.YEAR)
        val monthOneBased = cal.get(Calendar.MONTH) + 1
        val currentMonthKey = String.format(Locale.US, "%04d-%02d", year, monthOneBased)
        val todayDay = cal.get(Calendar.DAY_OF_MONTH)
        val maxDayInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

        fun templateKey(expense: Expense): Triple<String, ExpenseCategory, String> {
            val normMerchant = normalizeMerchant(expense.merchantName)
            val normCurrency = CurrencyCatalog.normalizeCode(expense.currency)
                .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
            return Triple(normMerchant, expense.parsedCategory, normCurrency)
        }

        val currentMonthExpensesByKey = expenses
            .filter { it.monthKey == currentMonthKey }
            .groupBy { templateKey(it) }

        return recurringExpenses
            .groupBy { templateKey(it) }
            .mapNotNull { (key, templates) ->
                if (key.first.isEmpty()) return@mapNotNull null
                val latest = templates.sortedWith(
                    compareByDescending<Expense> { it.receiptDate }
                        .thenByDescending { it.createdAt?.toDate()?.time ?: 0L }
                ).first()

                val rawDueDay = (latest.dueDayOfMonth
                    ?: parseDayOfMonth(latest.receiptDate)
                    ?: 1).coerceIn(1, 31)
                val effectiveDay = rawDueDay.coerceAtMost(maxDayInMonth)
                val dueDateIso = String.format(Locale.US, "%s-%02d", currentMonthKey, effectiveDay)
                val daysUntil = effectiveDay - todayDay

                val registeredThisMonth = currentMonthExpensesByKey[key]
                    ?.sortedByDescending { it.receiptDate }
                    ?.firstOrNull()

                val status = when {
                    registeredThisMonth != null -> RecurringReminderStatus.REGISTERED_THIS_MONTH
                    daysUntil < 0 -> RecurringReminderStatus.OVERDUE
                    daysUntil <= 5 -> RecurringReminderStatus.DUE_SOON
                    else -> RecurringReminderStatus.UPCOMING
                }

                RecurringBillReminder(
                    templateExpense = latest,
                    merchantName = latest.merchantName,
                    category = latest.parsedCategory,
                    currency = key.third,
                    estimatedAmount = roundTwo(latest.totalAmount),
                    taxAmount = roundTwo(latest.taxAmount),
                    subtotalAmount = roundTwo(latest.subtotalAmount),
                    dueDayOfMonth = rawDueDay,
                    effectiveDueDayThisMonth = effectiveDay,
                    dueDateIsoThisMonth = dueDateIso,
                    daysUntilDue = daysUntil,
                    status = status,
                    registeredExpenseIdThisMonth = registeredThisMonth?.id
                )
            }
            .sortedWith(
                compareBy<RecurringBillReminder> { reminder ->
                    when (reminder.status) {
                        RecurringReminderStatus.OVERDUE -> 0
                        RecurringReminderStatus.DUE_SOON -> 1
                        RecurringReminderStatus.UPCOMING -> 2
                        RecurringReminderStatus.REGISTERED_THIS_MONTH -> 3
                    }
                }
                    .thenBy { it.daysUntilDue }
                    .thenBy { it.merchantName.lowercase(Locale.US) }
            )
    }

    fun buildCurrencyTrends(
        expenses: List<Expense>,
        referenceDate: Date,
        preferredCurrency: String = CurrencyCatalog.DEFAULT_CURRENCY_CODE,
        monthsCount: Int = 6
    ): List<CurrencyTrendsData> {
        if (expenses.isEmpty()) return emptyList()

        val safeMonthsCount = monthsCount.coerceIn(2, 12)
        val cal = Calendar.getInstance().apply {
            time = referenceDate
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val monthWindow = (0 until safeMonthsCount).map { offset ->
            val monthCal = (cal.clone() as Calendar).apply {
                add(Calendar.MONTH, -(safeMonthsCount - 1 - offset))
            }
            val y = monthCal.get(Calendar.YEAR)
            val mIdx = monthCal.get(Calendar.MONTH)
            val key = String.format(Locale.US, "%04d-%02d", y, mIdx + 1)
            val shortLabel = shortMonthLabelsEs[mIdx.coerceIn(0, 11)]
            key to shortLabel
        }

        val currentMonthKey = monthWindow.last().first
        val previousMonthKey = monthWindow[monthWindow.lastIndex - 1].first

        val normalizedPreferred = CurrencyCatalog.normalizeCode(preferredCurrency)
            .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }

        return expenses
            .groupBy { expense ->
                CurrencyCatalog.normalizeCode(expense.currency)
                    .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
            }
            .map { (currency, currencyExpenses) ->
                val byMonth = currencyExpenses.groupBy { it.monthKey }
                val points = monthWindow.map { (monthKey, shortLabel) ->
                    val list = byMonth[monthKey].orEmpty()
                    MonthlyTrendPoint(
                        monthKey = monthKey,
                        shortLabel = shortLabel,
                        totalAmount = roundTwo(list.sumOf { it.totalAmount.coerceAtLeast(0.0) }),
                        receiptCount = list.size
                    )
                }

                val currentExpenses = byMonth[currentMonthKey].orEmpty()
                val previousExpenses = byMonth[previousMonthKey].orEmpty()
                val currentTotal = roundTwo(currentExpenses.sumOf { it.totalAmount.coerceAtLeast(0.0) })
                val previousTotal = roundTwo(previousExpenses.sumOf { it.totalAmount.coerceAtLeast(0.0) })
                val deltaAmount = roundTwo(currentTotal - previousTotal)
                val deltaPct = if (previousTotal > 0.0) {
                    roundOne(((currentTotal - previousTotal) / previousTotal) * 100.0)
                } else {
                    null
                }

                val currentByCat = currentExpenses.groupBy { it.parsedCategory }
                    .mapValues { (_, list) -> roundTwo(list.sumOf { it.totalAmount.coerceAtLeast(0.0) }) }
                val prevByCat = previousExpenses.groupBy { it.parsedCategory }
                    .mapValues { (_, list) -> roundTwo(list.sumOf { it.totalAmount.coerceAtLeast(0.0) }) }
                val allCats = (currentByCat.keys + prevByCat.keys).distinct()
                val topCategoryDelta = allCats.mapNotNull { cat ->
                    val curAmt = currentByCat[cat] ?: 0.0
                    val prevAmt = prevByCat[cat] ?: 0.0
                    val diff = roundTwo(curAmt - prevAmt)
                    if (abs(diff) < 0.01) {
                        null
                    } else {
                        val catPct = if (prevAmt > 0.0) roundOne((diff / prevAmt) * 100.0) else null
                        CategoryDeltaHighlight(
                            category = cat,
                            currentAmount = curAmt,
                            previousAmount = prevAmt,
                            deltaAmount = diff,
                            deltaPercentage = catPct
                        )
                    }
                }.maxByOrNull { abs(it.deltaAmount) }

                CurrencyTrendsData(
                    currency = currency,
                    comparison = MonthlyComparisonSummary(
                        currency = currency,
                        currentMonthKey = currentMonthKey,
                        previousMonthKey = previousMonthKey,
                        currentMonthTotal = currentTotal,
                        previousMonthTotal = previousTotal,
                        deltaAmount = deltaAmount,
                        deltaPercentage = deltaPct,
                        currentReceiptCount = currentExpenses.size,
                        previousReceiptCount = previousExpenses.size,
                        topCategoryDelta = topCategoryDelta
                    ),
                    lastSixMonths = points
                )
            }
            .sortedWith(
                compareByDescending<CurrencyTrendsData> { it.currency == normalizedPreferred }
                    .thenByDescending { it.comparison.currentReceiptCount + it.comparison.previousReceiptCount }
                    .thenBy { it.currency }
            )
    }

    fun findPotentialDuplicates(
        draft: ExpenseDraftInput,
        existingExpenses: List<Expense>,
        excludeExpenseId: String? = null
    ): List<DuplicateMatch> {
        val draftMerchant = normalizeMerchant(draft.merchantName)
        if (draftMerchant.isEmpty() || draft.totalAmount <= 0.0) return emptyList()

        val draftCurrency = CurrencyCatalog.normalizeCode(draft.currency)
            .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
        val draftEpochDay = parseIsoEpochDays(draft.receiptDate) ?: return emptyList()

        return existingExpenses
            .asSequence()
            .filter { it.id != excludeExpenseId }
            .filter {
                val existingCurrency = CurrencyCatalog.normalizeCode(it.currency)
                    .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
                existingCurrency == draftCurrency
            }
            .mapNotNull { existing ->
                val existingEpochDay = parseIsoEpochDays(existing.receiptDate) ?: return@mapNotNull null
                val dayDiff = abs(draftEpochDay - existingEpochDay)
                if (dayDiff > 1L) return@mapNotNull null

                val amountDiff = abs(draft.totalAmount - existing.totalAmount)
                val relDiff = amountDiff / max(existing.totalAmount, 1.0)
                val exactAmount = amountDiff <= 0.01
                val closeAmount = amountDiff <= 1.0 || relDiff <= 0.01
                if (!closeAmount) return@mapNotNull null

                val existingMerchant = normalizeMerchant(existing.merchantName)
                val exactMerchant = draftMerchant == existingMerchant
                val similarMerchant = exactMerchant || areMerchantsSimilar(draftMerchant, existingMerchant)

                when {
                    dayDiff == 0L && exactAmount && similarMerchant -> DuplicateMatch(
                        existingExpense = existing,
                        reasonEs = "Mismo comercio, fecha e importe exacto",
                        confidenceScore = if (exactMerchant) 100 else 94
                    )
                    similarMerchant && dayDiff <= 1L && closeAmount -> DuplicateMatch(
                        existingExpense = existing,
                        reasonEs = if (dayDiff == 0L) {
                            "Comercio y monto casi idénticos en la misma fecha"
                        } else {
                            "Mismo comercio y monto registrado con 1 día de diferencia"
                        },
                        confidenceScore = 88
                    )
                    dayDiff == 0L && exactAmount && draft.category == existing.parsedCategory -> DuplicateMatch(
                        existingExpense = existing,
                        reasonEs = "Mismo importe, categoría y fecha",
                        confidenceScore = 76
                    )
                    else -> null
                }
            }
            .sortedByDescending { it.confidenceScore }
            .take(3)
            .toList()
    }

    private fun areMerchantsSimilar(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        if (a.length >= 4 && b.length >= 4 && (a.contains(b) || b.contains(a))) return true
        val tokensA = a.split(" ").filter { it.length >= 2 }.toSet()
        val tokensB = b.split(" ").filter { it.length >= 2 }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return false
        val intersection = tokensA.intersect(tokensB).size
        val union = tokensA.union(tokensB).size
        return union > 0 && (intersection.toDouble() / union.toDouble()) >= 0.6
    }

    private fun parseDayOfMonth(isoDate: String): Int? {
        if (isoDate.length < 10) return null
        return isoDate.substring(8, 10).toIntOrNull()?.takeIf { it in 1..31 }
    }

    private fun parseIsoEpochDays(isoDate: String): Long? {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
            }
            val date = parser.parse(isoDate.trim()) ?: return null
            date.time / 86_400_000L
        } catch (_: Exception) {
            null
        }
    }

    private fun roundTwo(value: Double): Double =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    private fun roundOne(value: Double): Double =
        BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).toDouble()
}
