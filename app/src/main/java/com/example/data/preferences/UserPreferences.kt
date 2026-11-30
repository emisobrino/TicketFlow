package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.CurrencyCatalog
import com.example.data.model.ExportFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class UserPreferences(
    val defaultCurrency: String = CurrencyCatalog.DEFAULT_CURRENCY_CODE,
    val favoriteCurrencies: Set<String> = emptySet(),
    val preferredExportFormat: ExportFormat = ExportFormat.CSV,
    val monthlySpendingLimit: Double = DEFAULT_MONTHLY_SPENDING_LIMIT
) {
    companion object {
        const val DEFAULT_MONTHLY_SPENDING_LIMIT = 25_000.0
        const val MAX_MONTHLY_SPENDING_LIMIT = 10_000_000.0
    }
}

interface UserPreferencesStore {
    fun observePreferences(scopeKey: String): Flow<UserPreferences>
    fun getPreferences(scopeKey: String): UserPreferences
    suspend fun setDefaultCurrency(scopeKey: String, currencyCode: String)
    suspend fun toggleFavoriteCurrency(scopeKey: String, currencyCode: String)
    suspend fun setPreferredExportFormat(scopeKey: String, format: ExportFormat)
    suspend fun setMonthlySpendingLimit(scopeKey: String, limit: Double)
    suspend fun resetPreferences(scopeKey: String)
}

class InMemoryUserPreferencesStore(
    initialByScope: Map<String, UserPreferences> = emptyMap()
) : UserPreferencesStore {
    private val flows = ConcurrentHashMap<String, MutableStateFlow<UserPreferences>>().apply {
        initialByScope.forEach { (key, prefs) ->
            put(key, MutableStateFlow(prefs))
        }
    }

    private fun flowFor(scopeKey: String): MutableStateFlow<UserPreferences> {
        return flows.getOrPut(scopeKey) { MutableStateFlow(UserPreferences()) }
    }

    override fun observePreferences(scopeKey: String): Flow<UserPreferences> =
        flowFor(scopeKey).asStateFlow()

    override fun getPreferences(scopeKey: String): UserPreferences =
        flowFor(scopeKey).value

    override suspend fun setDefaultCurrency(scopeKey: String, currencyCode: String) {
        val normalized = CurrencyCatalog.normalizeCode(currencyCode)
            .takeIf { it in CurrencyCatalog.supportedCodes }
            ?: CurrencyCatalog.DEFAULT_CURRENCY_CODE
        val flow = flowFor(scopeKey)
        flow.value = flow.value.copy(defaultCurrency = normalized)
    }

    override suspend fun toggleFavoriteCurrency(scopeKey: String, currencyCode: String) {
        val normalized = CurrencyCatalog.normalizeCode(currencyCode)
        if (normalized !in CurrencyCatalog.supportedCodes) return
        val flow = flowFor(scopeKey)
        val current = flow.value.favoriteCurrencies
        val updated = if (normalized in current) current - normalized else current + normalized
        flow.value = flow.value.copy(favoriteCurrencies = updated)
    }

    override suspend fun setPreferredExportFormat(scopeKey: String, format: ExportFormat) {
        val flow = flowFor(scopeKey)
        flow.value = flow.value.copy(preferredExportFormat = format)
    }

    override suspend fun setMonthlySpendingLimit(scopeKey: String, limit: Double) {
        val sanitized = sanitizeMonthlyLimit(limit)
        val flow = flowFor(scopeKey)
        flow.value = flow.value.copy(monthlySpendingLimit = sanitized)
    }

    override suspend fun resetPreferences(scopeKey: String) {
        flowFor(scopeKey).value = UserPreferences()
    }
}

class SharedPreferencesUserPreferencesStore(
    context: Context
) : UserPreferencesStore {

    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    private val flows = ConcurrentHashMap<String, MutableStateFlow<UserPreferences>>()

    override fun observePreferences(scopeKey: String): Flow<UserPreferences> =
        flowFor(scopeKey).asStateFlow()

    override fun getPreferences(scopeKey: String): UserPreferences =
        flowFor(scopeKey).value

    override suspend fun setDefaultCurrency(scopeKey: String, currencyCode: String) {
        val normalized = CurrencyCatalog.normalizeCode(currencyCode)
            .takeIf { it in CurrencyCatalog.supportedCodes }
            ?: CurrencyCatalog.DEFAULT_CURRENCY_CODE
        prefs.edit()
            .putString(defaultCurrencyKey(scopeKey), normalized)
            .apply()
        val flow = flowFor(scopeKey)
        flow.value = flow.value.copy(defaultCurrency = normalized)
    }

    override suspend fun toggleFavoriteCurrency(scopeKey: String, currencyCode: String) {
        val normalized = CurrencyCatalog.normalizeCode(currencyCode)
        if (normalized !in CurrencyCatalog.supportedCodes) return
        val flow = flowFor(scopeKey)
        val current = flow.value.favoriteCurrencies
        val updated = if (normalized in current) current - normalized else current + normalized
        prefs.edit()
            .putStringSet(favoritesKey(scopeKey), updated)
            .apply()
        flow.value = flow.value.copy(favoriteCurrencies = updated)
    }

    override suspend fun setPreferredExportFormat(scopeKey: String, format: ExportFormat) {
        prefs.edit()
            .putString(exportFormatKey(scopeKey), format.name)
            .apply()
        val flow = flowFor(scopeKey)
        flow.value = flow.value.copy(preferredExportFormat = format)
    }

    override suspend fun setMonthlySpendingLimit(scopeKey: String, limit: Double) {
        val sanitized = sanitizeMonthlyLimit(limit)
        prefs.edit()
            .putLong(monthlyLimitKey(scopeKey), java.lang.Double.doubleToRawLongBits(sanitized))
            .apply()
        val flow = flowFor(scopeKey)
        flow.value = flow.value.copy(monthlySpendingLimit = sanitized)
    }

    override suspend fun resetPreferences(scopeKey: String) {
        prefs.edit()
            .remove(defaultCurrencyKey(scopeKey))
            .remove(favoritesKey(scopeKey))
            .remove(exportFormatKey(scopeKey))
            .remove(monthlyLimitKey(scopeKey))
            .apply()
        flowFor(scopeKey).value = UserPreferences()
    }

    private fun flowFor(scopeKey: String): MutableStateFlow<UserPreferences> {
        return flows.getOrPut(scopeKey) { MutableStateFlow(readFromDisk(scopeKey)) }
    }

    private fun readFromDisk(scopeKey: String): UserPreferences {
        val rawCurrency = prefs.getString(defaultCurrencyKey(scopeKey), null).orEmpty()
        val defaultCurrency = CurrencyCatalog.normalizeCode(rawCurrency)
            .takeIf { it in CurrencyCatalog.supportedCodes }
            ?: CurrencyCatalog.DEFAULT_CURRENCY_CODE

        val rawFavorites = prefs.getStringSet(favoritesKey(scopeKey), emptySet()).orEmpty()
        val favorites = rawFavorites
            .map { CurrencyCatalog.normalizeCode(it) }
            .filter { it in CurrencyCatalog.supportedCodes }
            .toSet()

        val format = ExportFormat.fromRaw(prefs.getString(exportFormatKey(scopeKey), null))
        val limitKey = monthlyLimitKey(scopeKey)
        val monthlyLimit = if (prefs.contains(limitKey)) {
            val decoded = java.lang.Double.longBitsToDouble(prefs.getLong(limitKey, 0L))
            if (decoded.isFinite() && decoded > 0.0) {
                decoded.coerceAtMost(UserPreferences.MAX_MONTHLY_SPENDING_LIMIT)
            } else {
                UserPreferences.DEFAULT_MONTHLY_SPENDING_LIMIT
            }
        } else {
            UserPreferences.DEFAULT_MONTHLY_SPENDING_LIMIT
        }
        return UserPreferences(
            defaultCurrency = defaultCurrency,
            favoriteCurrencies = favorites,
            preferredExportFormat = format,
            monthlySpendingLimit = monthlyLimit
        )
    }

    private fun defaultCurrencyKey(scopeKey: String) = "${scopeKey}__default_currency"
    private fun favoritesKey(scopeKey: String) = "${scopeKey}__favorite_currencies"
    private fun exportFormatKey(scopeKey: String) = "${scopeKey}__preferred_export_format"
    private fun monthlyLimitKey(scopeKey: String) = "${scopeKey}__monthly_spending_limit"

    companion object {
        private const val PREFS_FILE = "ticketflow_user_preferences"

        @Volatile
        private var INSTANCE: SharedPreferencesUserPreferencesStore? = null

        fun getInstance(context: Context): SharedPreferencesUserPreferencesStore {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SharedPreferencesUserPreferencesStore(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }

        fun scopeKey(userId: String, isLocalTest: Boolean): String {
            return if (isLocalTest) {
                "local_mode"
            } else {
                "uid_${userId.trim()}"
            }
        }
    }
}

private fun sanitizeMonthlyLimit(limit: Double): Double {
    if (!limit.isFinite() || limit <= 0.0) {
        return UserPreferences.DEFAULT_MONTHLY_SPENDING_LIMIT
    }
    return java.math.BigDecimal.valueOf(limit.coerceAtMost(UserPreferences.MAX_MONTHLY_SPENDING_LIMIT))
        .setScale(2, java.math.RoundingMode.HALF_UP)
        .toDouble()
}
