package com.example.data.model

import java.util.Currency
import java.util.Locale

data class CurrencyOption(
    val code: String,
    val nameEs: String
)

enum class ExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    CSV(label = "CSV", extension = "csv", mimeType = "text/csv"),
    PDF(label = "PDF", extension = "pdf", mimeType = "application/pdf");

    companion object {
        fun fromRaw(raw: String?): ExportFormat {
            if (raw.isNullOrBlank()) return CSV
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: CSV
        }
    }
}

data class ExportFilterSnapshot(
    val periodLabel: String,
    val categoryLabel: String? = null,
    val searchQuery: String = "",
    val onlyDeductible: Boolean = false,
    val reportTitle: String = "Reporte Contable",
    val deductibleLabel: String? = null,
    val currencyLabel: String? = null,
    val sourceLabel: String? = null,
    val sortLabel: String? = null
)

object CurrencyCatalog {
    const val DEFAULT_CURRENCY_CODE = "UYU"

    val currencies: List<CurrencyOption> = listOf(
        CurrencyOption("USD", "Dólar estadounidense"),
        CurrencyOption("EUR", "Euro"),
        CurrencyOption("UYU", "Peso uruguayo"),
        CurrencyOption("GBP", "Libra esterlina"),
        CurrencyOption("ARS", "Peso argentino"),
        CurrencyOption("BRL", "Real brasileño"),
        CurrencyOption("CLP", "Peso chileno"),
        CurrencyOption("PYG", "Guaraní paraguayo"),
        CurrencyOption("PEN", "Sol peruano"),
        CurrencyOption("COP", "Peso colombiano"),
        CurrencyOption("MXN", "Peso mexicano")
    )

    val supportedCodes: Set<String> = currencies.map { it.code }.toSet()

    private val byCode: Map<String, CurrencyOption> = currencies.associateBy { it.code }

    fun normalizeCode(raw: String): String {
        return raw.trim()
            .uppercase(Locale.US)
            .replace(Regex("[^A-Z]"), "")
            .take(6)
    }

    fun findByCode(code: String): CurrencyOption? {
        return byCode[normalizeCode(code)]
    }

    fun displayName(code: String): String {
        val normalized = normalizeCode(code).ifBlank { DEFAULT_CURRENCY_CODE }
        return byCode[normalized]?.nameEs ?: "Moneda ($normalized)"
    }

    fun isValidIsoCurrencyCode(raw: String): Boolean {
        val normalized = normalizeCode(raw)
        if (!Regex("^[A-Z]{3}$").matches(normalized)) return false
        if (normalized == "XXX" || normalized == "XTS") return false
        if (normalized in supportedCodes) return true
        return try {
            Currency.getInstance(normalized)
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    data class SettingsPartition(
        val favorites: List<CurrencyOption>,
        val all: List<CurrencyOption>
    )

    data class DropdownPartition(
        val outsideCatalogCode: String?,
        val favorites: List<CurrencyOption>,
        val remainingAll: List<CurrencyOption>
    )

    fun partitionForSettings(favoriteCodes: Set<String>): SettingsPartition {
        val normalizedFavorites = favoriteCodes.map(::normalizeCode).toSet()
        return SettingsPartition(
            favorites = currencies.filter { it.code in normalizedFavorites },
            all = currencies
        )
    }

    fun partitionForDropdown(
        favoriteCodes: Set<String>,
        currentCode: String
    ): DropdownPartition {
        val normalizedCurrent = normalizeCode(currentCode).ifBlank { DEFAULT_CURRENCY_CODE }
        val normalizedFavorites = favoriteCodes.map(::normalizeCode).toSet()
        val outsideCatalog = normalizedCurrent.takeIf { it !in supportedCodes }
        val favorites = currencies.filter { it.code in normalizedFavorites }
        val remaining = currencies.filter { it.code !in normalizedFavorites }
        return DropdownPartition(
            outsideCatalogCode = outsideCatalog,
            favorites = favorites,
            remainingAll = remaining
        )
    }
}
