package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.model.CurrencyCatalog
import com.example.data.model.ExpenseCategory
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Currency
import java.util.Locale

fun formatCurrency(
    amount: Double,
    currencyCode: String = CurrencyCatalog.DEFAULT_CURRENCY_CODE
): String {
    return try {
        val format = NumberFormat.getCurrencyInstance(Locale("es", "US"))
        format.currency = Currency.getInstance(currencyCode.uppercase(Locale.US))
        format.format(amount)
    } catch (_: Exception) {
        String.format(Locale.US, "%s %.2f", currencyCode, amount)
    }
}

fun formatCurrencyWithCode(
    amount: Double,
    currencyCode: String = CurrencyCatalog.DEFAULT_CURRENCY_CODE
): String {
    val normalized = currencyCode.trim().uppercase(Locale.US)
        .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
    val formatted = formatCurrency(amount, normalized)
    return if (formatted.contains(normalized, ignoreCase = true)) {
        formatted
    } else {
        "$formatted $normalized"
    }
}

fun formatMonthLabel(monthKey: String): String {
    if (monthKey == "ALL") return "Todo el historial"
    return try {
        val parser = SimpleDateFormat("yyyy-MM", Locale.US)
        val date = parser.parse(monthKey) ?: return monthKey
        val formatter = SimpleDateFormat("MMM yyyy", Locale("es", "ES"))
        formatter.format(date).replaceFirstChar { it.uppercase() }
    } catch (_: Exception) {
        monthKey
    }
}

fun formatReadableDate(isoDate: String): String {
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val date = parser.parse(isoDate) ?: return isoDate
        val formatter = SimpleDateFormat("dd MMM yyyy", Locale("es", "ES"))
        formatter.format(date)
    } catch (_: Exception) {
        isoDate
    }
}

fun ExpenseCategory.icon(): ImageVector = when (this) {
    ExpenseCategory.FUEL -> Icons.Rounded.LocalGasStation
    ExpenseCategory.TOOLS -> Icons.Rounded.Build
    ExpenseCategory.MEALS -> Icons.Rounded.Restaurant
    ExpenseCategory.TRANSPORT -> Icons.Rounded.DirectionsCar
    ExpenseCategory.SERVICES -> Icons.Rounded.ElectricalServices
    ExpenseCategory.RENT -> Icons.Rounded.Home
    ExpenseCategory.COMMON_EXPENSES -> Icons.Rounded.Apartment
    ExpenseCategory.CLOTHING -> Icons.Rounded.Checkroom
    ExpenseCategory.TECHNOLOGY -> Icons.Rounded.Devices
    ExpenseCategory.CARD_PAYMENT -> Icons.Rounded.CreditCard
    ExpenseCategory.OTHER -> Icons.Rounded.ReceiptLong
}

fun ExpenseCategory.accentColor(): Color = when (this) {
    ExpenseCategory.FUEL -> Color(0xFFD97706)
    ExpenseCategory.TOOLS -> Color(0xFF285F75)
    ExpenseCategory.MEALS -> Color(0xFFC2410C)
    ExpenseCategory.TRANSPORT -> Color(0xFF4F46E5)
    ExpenseCategory.SERVICES -> Color(0xFF0F766E)
    ExpenseCategory.RENT -> Color(0xFF7C3AED)
    ExpenseCategory.COMMON_EXPENSES -> Color(0xFF0284C7)
    ExpenseCategory.CLOTHING -> Color(0xFFDB2777)
    ExpenseCategory.TECHNOLOGY -> Color(0xFF2563EB)
    ExpenseCategory.CARD_PAYMENT -> Color(0xFFBE123C)
    ExpenseCategory.OTHER -> Color(0xFF57606A)
}
