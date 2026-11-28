package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.model.ExpenseCategory
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Currency
import java.util.Locale

fun formatCurrency(amount: Double, currencyCode: String = "USD"): String {
    return try {
        val format = NumberFormat.getCurrencyInstance(Locale("es", "US"))
        format.currency = Currency.getInstance(currencyCode.uppercase(Locale.US))
        format.format(amount)
    } catch (_: Exception) {
        String.format(Locale.US, "%s %.2f", currencyCode, amount)
    }
}

fun formatCurrencyWithCode(amount: Double, currencyCode: String = "USD"): String {
    val normalized = currencyCode.trim().uppercase(Locale.US).ifBlank { "USD" }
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
    ExpenseCategory.MATERIALS -> Icons.Rounded.Construction
    ExpenseCategory.FUEL -> Icons.Rounded.LocalGasStation
    ExpenseCategory.TOOLS -> Icons.Rounded.Build
    ExpenseCategory.MEALS -> Icons.Rounded.Restaurant
    ExpenseCategory.TRANSPORT -> Icons.Rounded.DirectionsCar
    ExpenseCategory.SERVICES -> Icons.Rounded.ElectricalServices
    ExpenseCategory.OTHER -> Icons.Rounded.ReceiptLong
}

fun ExpenseCategory.accentColor(): Color = when (this) {
    ExpenseCategory.MATERIALS -> Color(0xFF0B5D42)
    ExpenseCategory.FUEL -> Color(0xFFD97706)
    ExpenseCategory.TOOLS -> Color(0xFF285F75)
    ExpenseCategory.MEALS -> Color(0xFFC2410C)
    ExpenseCategory.TRANSPORT -> Color(0xFF4F46E5)
    ExpenseCategory.SERVICES -> Color(0xFF0F766E)
    ExpenseCategory.OTHER -> Color(0xFF57606A)
}
