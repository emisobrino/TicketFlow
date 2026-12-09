package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class SyncStatus {
    SYNCED,
    PENDING_CREATE,
    PENDING_UPDATE,
    PENDING_DELETE;

    companion object {
        fun fromRaw(raw: String?): SyncStatus {
            if (raw.isNullOrBlank()) return SYNCED
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: SYNCED
        }
    }
}

enum class ExpenseCategory(
    val labelEs: String,
    val examplesEs: String? = null
) {
    FUEL("Combustible"),
    TOOLS("Herramientas"),
    MEALS("Comida"),
    TRANSPORT("Transporte"),
    SERVICES("Servicios", "UTE, Antel, agua, internet"),
    RENT("Alquiler"),
    COMMON_EXPENSES("Gastos comunes"),
    CLOTHING("Ropa"),
    TECHNOLOGY("Tecnología"),
    CARD_PAYMENT("Pago de tarjetas"),
    OTHER("Otros");

    companion object {
        fun fromRaw(raw: String?): ExpenseCategory {
            if (raw.isNullOrBlank()) return OTHER
            val normalized = raw.trim()
            entries.firstOrNull { it.name.equals(normalized, ignoreCase = true) }?.let { return it }
            entries.firstOrNull { it.labelEs.equals(normalized, ignoreCase = true) }?.let { return it }

            return when (normalized.lowercase()) {
                "alquiler", "renta", "arrendamiento" -> RENT
                "gastos comunes", "gastos_comunes", "expensas" -> COMMON_EXPENSES
                "ropa", "indumentaria", "vestimenta" -> CLOTHING
                "tecnologia", "tecnología", "tech", "electronica", "electrónica" -> TECHNOLOGY
                "pago de tarjetas", "pago tarjetas", "pago_tarjetas", "tarjeta", "tarjetas" -> CARD_PAYMENT
                "servicios", "ute", "antel", "ose", "internet", "energia", "energía" -> SERVICES
                "combustible", "nafta", "gasolina" -> FUEL
                "herramientas" -> TOOLS
                "comida", "alimentacion", "alimentación" -> MEALS
                "transporte", "movilidad" -> TRANSPORT
                else -> OTHER
            }
        }
    }
}

enum class ExpenseSource {
    AI_SCAN,
    MANUAL;

    companion object {
        fun fromRaw(raw: String?): ExpenseSource {
            if (raw.isNullOrBlank()) return MANUAL
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: MANUAL
        }
    }
}

@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val userId: String = "",
    val merchantName: String = "",
    val totalAmount: Double = 0.0,
    val taxAmount: Double = 0.0,
    val subtotalAmount: Double = 0.0,
    val currency: String = CurrencyCatalog.DEFAULT_CURRENCY_CODE,
    val category: String = ExpenseCategory.OTHER.name,
    val receiptDate: String = "",
    val monthKey: String = "",
    val projectTag: String? = null,
    val deductible: Boolean = true,
    val notes: String? = null,
    val lineItemsSummary: List<String> = emptyList(),
    val source: String = ExpenseSource.AI_SCAN.name,
    val recurring: Boolean = false,
    val dueDayOfMonth: Int? = null,
    val attachmentUri: String? = null,
    val attachmentMimeType: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val syncStatus: String = SyncStatus.SYNCED.name
) {
    val parsedCategory: ExpenseCategory
        get() = ExpenseCategory.fromRaw(category)

    val parsedSource: ExpenseSource
        get() = ExpenseSource.fromRaw(source)

    @get:Exclude
    val parsedSyncStatus: SyncStatus
        get() = SyncStatus.fromRaw(syncStatus)
}

data class ExpenseDraftInput(
    val merchantName: String,
    val totalAmount: Double,
    val taxAmount: Double,
    val subtotalAmount: Double,
    val currency: String,
    val category: ExpenseCategory,
    val receiptDate: String,
    val projectTag: String,
    val deductible: Boolean,
    val notes: String,
    val lineItemsSummary: List<String>,
    val source: ExpenseSource,
    val confidenceNote: String? = null,
    val recurring: Boolean = false,
    val dueDayOfMonth: Int? = null,
    val attachmentUri: String? = null,
    val attachmentMimeType: String? = null
)

data class CategoryBreakdown(
    val category: ExpenseCategory,
    val currency: String = CurrencyCatalog.DEFAULT_CURRENCY_CODE,
    val totalAmount: Double,
    val count: Int,
    val fraction: Float
)

data class CurrencySummary(
    val currency: String,
    val totalSpent: Double,
    val totalTax: Double,
    val deductibleTotal: Double,
    val nonDeductibleTotal: Double,
    val deductibleRatio: Float,
    val receiptCount: Int,
    val categories: List<CategoryBreakdown>
)

data class ExpenseSummary(
    val receiptCount: Int = 0,
    val currencySummaries: List<CurrencySummary> = emptyList()
) {
    val hasMixedCurrencies: Boolean
        get() = currencySummaries.size > 1

    val primarySummary: CurrencySummary?
        get() = currencySummaries.firstOrNull()

    val primaryCurrency: String
        get() = primarySummary?.currency ?: CurrencyCatalog.DEFAULT_CURRENCY_CODE

    val totalSpent: Double
        get() = primarySummary?.totalSpent ?: 0.0

    val totalTax: Double
        get() = primarySummary?.totalTax ?: 0.0

    val deductibleTotal: Double
        get() = primarySummary?.deductibleTotal ?: 0.0

    val categories: List<CategoryBreakdown>
        get() = primarySummary?.categories.orEmpty()
}
