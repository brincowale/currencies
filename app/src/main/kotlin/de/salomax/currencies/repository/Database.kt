package de.salomax.currencies.repository

import android.content.Context
import android.content.Context.MODE_PRIVATE
import android.content.SharedPreferences
import androidx.lifecycle.LiveData
import androidx.lifecycle.map
import de.salomax.currencies.model.ApiProvider
import de.salomax.currencies.model.Currency
import de.salomax.currencies.model.ExchangeRates
import de.salomax.currencies.util.*
import java.time.LocalDate

class Database(context: Context) {

    /*
     * current exchange rates from api =============================================================
     */
    private val prefsRates: SharedPreferences = context.getSharedPreferences("rates", MODE_PRIVATE)

    private val keyDate = "_date"
    private val keyBaseRate = "_base"
    private val keyProvider = "_provider"
    private val keyNextUpdate = "_nextUpdate"
    private val keyLastUpdate = "_lastUpdate"

    fun insertExchangeRates(items: ExchangeRates) {
        // don't insert null-values. this would clear the cache
        if (items.date != null)
            prefsRates.apply {
                val editor = edit()
                // clear old values
                editor.clear()
                // apply new ones
                editor.putString(keyDate, items.date.toString())
                editor.putString(keyBaseRate, items.base?.iso4217Alpha())
                editor.putInt(keyProvider, items.provider?.id ?: -1)
                editor.putLong(keyNextUpdate, items.nextUpdate ?: -1)
                editor.putLong(keyLastUpdate, items.lastUpdate ?: -1)
                items.rates?.forEach { rate ->
                    editor.putFloat(rate.currency.iso4217Alpha(), rate.value)
                }
                // persist
                editor.apply()
            }
    }

    fun getExchangeRates(): LiveData<ExchangeRates?> {
        return SharedPreferenceExchangeRatesLiveData(prefsRates)
    }

    fun getDate(): LocalDate? {
        return prefsRates.getString(keyDate, null)?.let { LocalDate.parse(it) }
    }

    /**
     * Unix timestamp (in seconds) of the next update announced by the provider.
     * Returns null, if the provider doesn't provide this information.
     */
    fun getNextUpdate(): Long? {
        return prefsRates.getLong(keyNextUpdate, -1).takeIf { it != -1L }
    }

    fun getCachedProvider(): ApiProvider? {
        return prefsRates.getInt(keyProvider, -1)
            .takeIf { it != -1 }
            ?.let { ApiProvider.fromId(it) }
    }

    /*
     * last state ==================================================================================
     */
    private val prefsLastState: SharedPreferences = context.getSharedPreferences("last_state", MODE_PRIVATE)

    private val keyLastCurrencies = "_last_currencies"
    private val keyActiveCurrency = "_active_currency"
    private val keyIsUpdating = "_isUpdating"

    private val defaultCurrencies = listOf(
        Currency.EUR,
        Currency.USD,
        Currency.CNY,
        Currency.JPY
    )

    fun saveLastUsedCurrencies(currencies: List<Currency>) {
        prefsLastState.edit()
            .putString(
                keyLastCurrencies,
                currencies.take(4).joinToString(",") { it.iso4217Alpha() }
            )
            .apply()
    }

    /**
     * Always returns four distinct currencies. Missing entries are filled with the defaults.
     */
    fun getLastUsedCurrencies(): List<Currency> {
        val stored = prefsLastState.getString(keyLastCurrencies, null)
            ?.split(",")
            ?.mapNotNull { Currency.fromString(it.trim()) }
            ?.distinct()
            .orEmpty()
        val result = stored.toMutableList()
        for (currency in defaultCurrencies) {
            if (result.size >= 4)
                break
            if (currency !in result)
                result.add(currency)
        }
        return result.take(4)
    }

    fun saveActiveCurrency(currency: Currency) {
        prefsLastState.edit().putString(keyActiveCurrency, currency.iso4217Alpha()).apply()
    }

    fun getActiveCurrency(): Currency {
        return prefsLastState.getString(keyActiveCurrency, null)
            ?.let { Currency.fromString(it) }
            ?: defaultCurrencies.first()
    }

    fun setUpdating(updating: Boolean) {
        prefsLastState.edit().putBoolean(keyIsUpdating, updating).apply()
    }

    fun isUpdating(): SharedPreferenceBooleanLiveData {
        return SharedPreferenceBooleanLiveData(prefsLastState, keyIsUpdating, false)
    }

    /*
     * starred currencies ==========================================================================
     */
    private val prefsStarredCurrencies: SharedPreferences = context.getSharedPreferences("starred_currencies", MODE_PRIVATE)

    private val keyStars = "_stars"
    private val keyStarredEnabled = "_starredActive"

    fun toggleCurrencyStar(currency: Currency) {
        prefsStarredCurrencies.apply {
            if (prefsStarredCurrencies.getStringSet(keyStars, HashSet<String>())!!.contains(currency.iso4217Alpha()))
                removeCurrencyStar(currency)
            else
                starCurrency(currency)
        }
    }

    fun getStarredCurrencies(): LiveData<Set<Currency>> {
        return SharedPreferenceStringSetLiveData(prefsStarredCurrencies, keyStars, HashSet())
            .map { set ->
                set.mapNotNull { code ->
                    Currency.fromString(code)
                }.toSet()
            }
    }

    private fun starCurrency(currency: Currency) {
        prefsStarredCurrencies.apply {
            edit().putStringSet(keyStars,
                prefsStarredCurrencies.getStringSet(keyStars, HashSet<String>())!!
                    .plus(currency.iso4217Alpha())
            ).apply()
        }
    }

    private fun removeCurrencyStar(currency: Currency) {
        prefsStarredCurrencies.apply {
            edit().putStringSet(keyStars,
                prefsStarredCurrencies.getStringSet(keyStars, HashSet<String>())!!
                    .minus(currency.iso4217Alpha())
            ).apply()
        }
    }

    fun isFilterStarredEnabled(): SharedPreferenceBooleanLiveData {
        return SharedPreferenceBooleanLiveData(prefsStarredCurrencies, keyStarredEnabled, false)
    }

    fun toggleStarredActive() {
        prefsStarredCurrencies.apply {
            edit().putBoolean(keyStarredEnabled,
                prefsStarredCurrencies.getBoolean(keyStarredEnabled, false).not()
            ).apply()
        }
    }

    /*
     * preferences =================================================================================
     */
    private val prefs: SharedPreferences = context.getSharedPreferences("prefs", MODE_PRIVATE)

    private val keyExchangeRateApiKey = "_api_exchangeRateApiKey"
    private val keyTheme = "_theme"
    private val keyPureBlackEnabled = "_pureBlackEnabled"
    private val keyFeeEnabled = "_feeEnabled"
    private val keyFeeValue = "_fee"

    /* api */

    fun getApiProvider(): ApiProvider = ApiProvider.EXCHANGERATE_API

    fun setExchangeRateApiKey(id: String?) {
        prefs.apply {
            edit().putString(keyExchangeRateApiKey, id).apply()
        }
    }

    fun getExchangeRateApiKey(): String? {
        return prefs.getString(keyExchangeRateApiKey, null)
    }

    fun getExchangeRateApiKeyAsync(): LiveData<String?> {
        return SharedPreferenceStringLiveData(prefs, keyExchangeRateApiKey, null)
    }

    /* theme */

    fun setTheme(theme: Int) {
        prefs.apply {
            edit().putInt(keyTheme, theme).apply()
        }
    }

    /**
     * 0 = MODE_NIGHT_NO
     * 1 = MODE_NIGHT_YES
     * 2 = MODE_NIGHT_FOLLOW_SYSTEM
     */
    fun getTheme(): Int {
        return prefs.getInt("_theme", 2)
    }

    fun setPureBlackEnabled(enabled: Boolean) {
        prefs.apply {
            edit().putBoolean(keyPureBlackEnabled, enabled).apply()
        }
    }

    fun isPureBlackEnabled(): Boolean {
        return prefs.getBoolean(keyPureBlackEnabled, false)
    }

    /* fee */

    fun setFeeEnabled(enabled: Boolean) {
        prefs.apply {
            edit().putBoolean(keyFeeEnabled, enabled).apply()
        }
    }

    fun isFeeEnabled(): LiveData<Boolean> {
        return SharedPreferenceBooleanLiveData(prefs, keyFeeEnabled, false)
    }

    fun setFee(fee: Float) {
        prefs.apply {
            edit().putFloat(keyFeeValue, fee).apply()
        }
    }

    fun getFee(): LiveData<Float> {
        return SharedPreferenceFloatLiveData(prefs, keyFeeValue, 0.5f)
    }

}
