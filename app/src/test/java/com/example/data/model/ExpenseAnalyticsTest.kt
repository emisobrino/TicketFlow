package com.example.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class ExpenseAnalyticsTest {

    private fun parseDate(iso: String) =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)!!

    private fun expense(
        id: String,
        merchant: String,
        total: Double,
        currency: String = "UYU",
        category: ExpenseCategory = ExpenseCategory.SERVICES,
        receiptDate: String = "2026-11-10",
        recurring: Boolean = false,
        dueDayOfMonth: Int? = null
    ) = Expense(
        id = id,
        userId = "user_a",
        merchantName = merchant,
        totalAmount = total,
        taxAmount = 0.0,
        subtotalAmount = total,
        currency = currency,
        category = category.name,
        receiptDate = receiptDate,
        monthKey = receiptDate.take(7),
        deductible = true,
        source = ExpenseSource.MANUAL.name,
        recurring = recurring,
        dueDayOfMonth = dueDayOfMonth
    )

    @Test
    fun `UT-55 buildRecurringReminders detects overdue, dueSoon, upcoming, and registered bills with day clamping`() {
        val reference = parseDate("2026-02-15") // February has 28 days
        val expenses = listOf(
            // Overdue: due day 5, last logged in Jan
            expense("1", "Alquiler Centro", 22000.0, category = ExpenseCategory.RENT, receiptDate = "2026-01-05", recurring = true, dueDayOfMonth = 5),
            // Due soon: due day 18 (3 days left), last logged in Jan
            expense("2", "UTE Energía", 2400.0, category = ExpenseCategory.SERVICES, receiptDate = "2026-01-18", recurring = true, dueDayOfMonth = 18),
            // Upcoming: due day 31 -> clamped to 28 in Feb (13 days left)
            expense("3", "Visa Banco", 8500.0, category = ExpenseCategory.CARD_PAYMENT, receiptDate = "2026-01-31", recurring = true, dueDayOfMonth = 31),
            // Already registered in Feb -> marked REGISTERED_THIS_MONTH
            expense("4", "Antel Fibra", 1650.0, category = ExpenseCategory.SERVICES, receiptDate = "2026-01-10", recurring = true, dueDayOfMonth = 10),
            expense("5", "Antel Fibra", 1700.0, category = ExpenseCategory.SERVICES, receiptDate = "2026-02-09", recurring = true, dueDayOfMonth = 10)
        )

        val reminders = ExpenseAnalyticsCalculator.buildRecurringReminders(expenses, reference)
        assertEquals(4, reminders.size)

        assertEquals("Alquiler Centro", reminders[0].merchantName)
        assertEquals(RecurringReminderStatus.OVERDUE, reminders[0].status)
        assertEquals(-10, reminders[0].daysUntilDue)

        assertEquals("UTE Energía", reminders[1].merchantName)
        assertEquals(RecurringReminderStatus.DUE_SOON, reminders[1].status)
        assertEquals(3, reminders[1].daysUntilDue)

        assertEquals("Visa Banco", reminders[2].merchantName)
        assertEquals(RecurringReminderStatus.UPCOMING, reminders[2].status)
        assertEquals(28, reminders[2].effectiveDueDayThisMonth)

        assertEquals("Antel Fibra", reminders[3].merchantName)
        assertEquals(RecurringReminderStatus.REGISTERED_THIS_MONTH, reminders[3].status)
        assertEquals("5", reminders[3].registeredExpenseIdThisMonth)
    }

    @Test
    fun `UT-56 buildCurrencyTrends separates currencies and computes 6-month window and deltas accurately`() {
        val reference = parseDate("2026-11-20")
        val expenses = listOf(
            expense("u1", "Alquiler", 20000.0, "UYU", ExpenseCategory.RENT, "2026-10-05"),
            expense("u2", "UTE", 2000.0, "UYU", ExpenseCategory.SERVICES, "2026-10-12"),
            expense("u3", "Alquiler", 20000.0, "UYU", ExpenseCategory.RENT, "2026-11-05"),
            expense("u4", "UTE", 4400.0, "UYU", ExpenseCategory.SERVICES, "2026-11-12"),
            expense("u5", "Supermercado", 2000.0, "UYU", ExpenseCategory.MEALS, "2026-06-15"),
            expense("d1", "AWS Cloud", 100.0, "USD", ExpenseCategory.TECHNOLOGY, "2026-11-01")
        )

        val trends = ExpenseAnalyticsCalculator.buildCurrencyTrends(
            expenses = expenses,
            referenceDate = reference,
            preferredCurrency = "UYU",
            monthsCount = 6
        )

        assertEquals(2, trends.size)
        val uyu = trends[0]
        assertEquals("UYU", uyu.currency)
        assertEquals(6, uyu.lastSixMonths.size)
        assertEquals(listOf("2026-06", "2026-07", "2026-08", "2026-09", "2026-10", "2026-11"), uyu.lastSixMonths.map { it.monthKey })
        assertEquals(2000.0, uyu.lastSixMonths[0].totalAmount, 0.01)
        assertEquals(0.0, uyu.lastSixMonths[1].totalAmount, 0.01)
        assertEquals(22000.0, uyu.comparison.previousMonthTotal, 0.01)
        assertEquals(24400.0, uyu.comparison.currentMonthTotal, 0.01)
        assertEquals(2400.0, uyu.comparison.deltaAmount, 0.01)
        assertEquals(10.9, uyu.comparison.deltaPercentage!!, 0.1)
        assertEquals(ExpenseCategory.SERVICES, uyu.comparison.topCategoryDelta?.category)

        val usd = trends[1]
        assertEquals("USD", usd.currency)
        assertEquals(100.0, usd.comparison.currentMonthTotal, 0.01)
        assertEquals(0.0, usd.comparison.previousMonthTotal, 0.01)
        assertNull(usd.comparison.deltaPercentage)
    }

    @Test
    fun `UT-57 findPotentialDuplicates matches same or near date and ignores self edits or currency mismatch`() {
        val existing = listOf(
            expense("exp_1", "Café Tortoni", 450.0, "UYU", ExpenseCategory.MEALS, "2026-11-18"),
            expense("exp_2", "ANCAP Ruta 1", 2500.0, "USD", ExpenseCategory.FUEL, "2026-11-18")
        )

        val duplicateDraft = ExpenseDraftInput(
            merchantName = "Cafe Tortoni",
            totalAmount = 450.0,
            taxAmount = 0.0,
            subtotalAmount = 450.0,
            currency = "UYU",
            category = ExpenseCategory.MEALS,
            receiptDate = "2026-11-18",
            projectTag = "",
            deductible = true,
            notes = "",
            lineItemsSummary = emptyList(),
            source = ExpenseSource.MANUAL
        )

        val matchesNew = ExpenseAnalyticsCalculator.findPotentialDuplicates(duplicateDraft, existing, excludeExpenseId = null)
        assertEquals(1, matchesNew.size)
        assertEquals("exp_1", matchesNew.first().existingExpense.id)
        assertEquals(100, matchesNew.first().confidenceScore)

        // Editing exp_1 itself must not trigger duplicate warning
        val matchesEdit = ExpenseAnalyticsCalculator.findPotentialDuplicates(duplicateDraft, existing, excludeExpenseId = "exp_1")
        assertTrue(matchesEdit.isEmpty())

        // Different currency must not collide
        val usdFuelInUyu = duplicateDraft.copy(merchantName = "ANCAP Ruta 1", totalAmount = 2500.0, currency = "UYU")
        assertTrue(ExpenseAnalyticsCalculator.findPotentialDuplicates(usdFuelInUyu, existing).isEmpty())
    }
}
