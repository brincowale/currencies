package de.salomax.currencies.viewmodel.main

import android.app.Application
import android.text.SpannableStringBuilder
import android.text.Spanned
import androidx.core.text.HtmlCompat
import androidx.core.text.bold
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.map
import de.salomax.currencies.R
import de.salomax.currencies.model.Currency
import de.salomax.currencies.model.ExchangeRates
import de.salomax.currencies.repository.Database
import de.salomax.currencies.repository.ExchangeRatesRepository
import de.salomax.currencies.util.getDecimalSeparator
import de.salomax.currencies.util.getLocale
import de.salomax.currencies.util.getSignificantDecimalPlaces
import de.salomax.currencies.util.hasAppendedCurrencySymbol
import de.salomax.currencies.util.toHumanReadableNumber
import org.mariuszgromada.math.mxparser.Expression
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Collator
import java.time.LocalDate
import java.time.ZoneId

data class CurrencyConversion(
    val currency: Currency,
    val value: SpannableStringBuilder,
    val valueAsDouble: Double
)

@Suppress("unused", "MemberVisibilityCanBePrivate")
class MainViewModel(val app: Application, onlyCache: Boolean = false) : AndroidViewModel(app) {

    constructor(app: Application) : this(app, false)

    class Factory(val app: Application, val onlyCache: Boolean = false) :
        ViewModelProvider.Factory {

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(app, onlyCache) as T
        }
    }

    private var repository: ExchangeRatesRepository = ExchangeRatesRepository(app)

    // repository data
    private var dbLiveItems: LiveData<ExchangeRates?>
    private var exchangeRates: LiveData<ExchangeRates?>
    private val starredLiveItems: LiveData<Set<Currency>>
    private val onlyShowStarred: LiveData<Boolean>
    private val liveError = repository.getError()

    // ui
    private var isUpdating: LiveData<Boolean> = repository.isUpdating()


    // number input
    private val currentBaseValueText = MutableLiveData("0")
    private val currentCalculationValueText = MutableLiveData<String?>()
    // after switching the active row, the first typed number replaces the converted value
    private var replaceInputOnNextNumber = false

    // currency selection: always exactly four rows, any of them can be the input
    private val selectedCurrencies = MutableLiveData<List<Currency>>()
    private val currentCurrencies: LiveData<List<Currency>>
    private val selectedActiveCurrency = MutableLiveData<Currency>()
    private val activeCurrency: LiveData<Currency>

    // fee
    private val isFeeEnabled: LiveData<Boolean>
    private val fee: LiveData<Float>

    /*
     * repository data =============================================================================
     */

    init {
        // only update if data is old: https://github.com/Formicka/exchangerate.host
        // "Rates are updated around midnight UTC every working day."
        val currentDate = LocalDate.now(ZoneId.of("UTC"))
        val cachedDate = Database(app).getDate()
        val currentProvider = Database(app).getApiProvider()
        val cachedProvider = Database(app).getCachedProvider()
        val nextUpdate = Database(app).getNextUpdate()
        val now = System.currentTimeMillis() / 1000

        dbLiveItems = when {
            // force-use cache
            onlyCache -> Database(app).getExchangeRates()
            // first run: fetch data
            cachedDate == null -> repository.getExchangeRates()
            // the provider announced when the next update will be available:
            // keep using the cache until then
            nextUpdate != null &&
                    cachedProvider == currentProvider &&
                    now < nextUpdate -> Database(app).getExchangeRates()
            // fetch if stored date is before the current date
            cachedDate.isBefore(currentDate) -> repository.getExchangeRates()
            // else just use the cached value
            else -> Database(app).getExchangeRates()
        }

        starredLiveItems = Database(app).getStarredCurrencies()
        onlyShowStarred = Database(app).isFilterStarredEnabled()

        isFeeEnabled = Database(getApplication()).isFeeEnabled()
        fee = Database(getApplication()).getFee()

        //
        exchangeRates = object : MediatorLiveData<ExchangeRates?>() {
            var liveItems: ExchangeRates? = null

            init {
                addSource(dbLiveItems) { liveItems = it; calc() }
                addSource(starredLiveItems) { calc() }
                addSource(onlyShowStarred) { calc() }
            }

            private fun calc() {
                liveItems?.let { rates ->
                    this.value = rates
                        // usa a copy with ...
                        .copy(
                            rates = rates.rates
                                // ... the correct sort order of the rates
                                ?.sortedWith(
                                    // sort by full name (locale-aware)
                                    compareBy(Collator.getInstance()) { rate ->
                                        rate.currency.fullName(app)
                                    }
                                )
                        )
                }
            }
        }

        // update currently selected currencies when rates are updated:
        // sometimes the selected rates aren't available anymore, so reset them
        selectedCurrencies.value = Database(app).getLastUsedCurrencies()
        selectedActiveCurrency.value = Database(app).getActiveCurrency()

        currentCurrencies = object : MediatorLiveData<List<Currency>>() {
            var selected: List<Currency>? = null
            var rates: ExchangeRates? = null

            init {
                addSource(selectedCurrencies) { selected = it; update() }
                addSource(exchangeRates) { rates = it; update() }
            }

            private fun update() {
                val selected = selected ?: emptyList()
                val available = rates?.rates?.map { it.currency }.orEmpty()
                if (available.isEmpty()) {
                    value = selected.take(4)
                    return
                }
                val result = selected.filter { it in available }.distinct().toMutableList()
                // fill up to four currencies, preferring the defaults
                val defaults = listOf(Currency.EUR, Currency.USD, Currency.CNY, Currency.JPY)
                for (currency in defaults + available) {
                    if (result.size >= 4)
                        break
                    if (currency in available && currency !in result)
                        result.add(currency)
                }
                value = result.take(4)
            }
        }

        activeCurrency = object : MediatorLiveData<Currency>() {
            var active: Currency? = null
            var currencies: List<Currency> = emptyList()

            init {
                addSource(selectedActiveCurrency) { active = it; update() }
                addSource(currentCurrencies) { currencies = it; update() }
            }

            private fun update() {
                val newValue = currencies.find { it == active }
                    ?: currencies.firstOrNull()
                    ?: active
                    ?: Currency.EUR
                value = newValue
                // the active currency isn't part of the list anymore: persist the fallback
                if (newValue != active) {
                    active = newValue
                    selectedActiveCurrency.value = newValue
                    Database(app).saveActiveCurrency(newValue)
                }
            }
        }
    }

    /**
     * all the current rates and/or an error message, if present
     */
    internal fun getExchangeRates(): LiveData<ExchangeRates?> {
        return exchangeRates
    }

    /**
     * update the data, without checking the cache
     */
    internal fun forceUpdateExchangeRate() {
        if (isUpdating.value != true)
            dbLiveItems = repository.getExchangeRates()
    }

    internal fun getExchangeRateApiKey(): String? {
        return Database(app).getExchangeRateApiKey()
    }

    internal fun setExchangeRateApiKey(key: String) {
        Database(app).setExchangeRateApiKey(key)
        forceUpdateExchangeRate()
    }

    /**
     * all the currencies that the user has starred
     */
    internal fun getStarredCurrencies(): LiveData<Set<Currency>> {
        return starredLiveItems
    }

    /**
     * whether the currencies should be filtered
     */
    internal fun isFilterStarredEnabled(): LiveData<Boolean> {
        return onlyShowStarred
    }

    /**
     * switch the starred-filter on/off
     */
    internal fun toggleStarredActive() {
        Database(getApplication()).toggleStarredActive()
    }

    /**
     * de-/star a currency
     */
    internal fun toggleCurrencyStar(currencyCode: Currency) {
        Database(getApplication()).toggleCurrencyStar(currencyCode)
    }

    /**
     * the error message, if present
     */
    internal fun getError(): LiveData<String?> = liveError

    /**
     * if the app is updating the rates
     */
    internal fun isUpdating(): LiveData<Boolean> = isUpdating

    /**
     * whether the fee should be included in the calculation
     */
    internal fun isFeeEnabled(): LiveData<Boolean> {
        return isFeeEnabled
    }

    /**
     * the fee amount
     */
    internal fun getFee(): LiveData<Float> {
        return fee
    }

    internal val ratesInformationFooter = object : MediatorLiveData<Spanned?>() {
        var exchangeRates: ExchangeRates? = null
        var baseCurrency: Currency? = null
        var currencyList: List<Currency> = emptyList()

        init {
            addSource(getExchangeRates()) { exchangeRates = it; update() }
            addSource(activeCurrency) { baseCurrency = it; update() }
            addSource(currentCurrencies) { currencyList = it; update() }
        }

        fun update() {
            val base = baseCurrency ?: return
            val rates = exchangeRates?.rates ?: return
            val baseValue = rates.find { it.currency == base }?.value ?: return

            // show all other currencies of the current selection in one line
            val conversions = currencyList
                .filter { it != base }
                .mapNotNull { currency ->
                    val rate = rates.find { it.currency == currency }?.value
                        ?: return@mapNotNull null
                    val converted = rate.div(baseValue)
                    val formatted = String.format(
                        getLocale(app),
                        "%.${converted.getSignificantDecimalPlaces(2)}f",
                        converted
                    )
                    "$formatted ${currency.iso4217Alpha()}"
                }
            if (conversions.isEmpty())
                return

            // create string
            this.value = HtmlCompat.fromHtml(
                app.getString(
                    R.string.info_conversion_multi,
                    "1",
                    base.iso4217Alpha(),
                    conversions.joinToString("  ·  ")
                ),
                HtmlCompat.FROM_HTML_MODE_LEGACY
            )
        }
    }

    /*
     * base and destination text ===================================================================
     */

    /**
     * the total base value
     */
    private val currentBaseValue = object : MediatorLiveData<String?>() {
        var baseValueText: String? = null
        var calculationValueText: String? = null

        init {
            addSource(currentBaseValueText) { baseValueText = it; update() }
            addSource(currentCalculationValueText) { calculationValueText= it; update() }
        }

        fun update() {
            if (isInCalculationMode())
                this.value = calculationValueText?.evaluateMathExpression()
            else
                this.value = baseValueText
        }

        // Turns e.g. "1 + 2 × 4" to "9"
        fun String.evaluateMathExpression(): String? {
            // change nice operators to proper computer operators
            var s = this
                .replace(" ", "")
                .replace("\u2212", "-")
                .replace("\u00D7", "*")
                .replace("\u00F7", "/")
            // fill, if last character is an operator
            when (s.trim().last()) {
                '/' -> s += "1"
                '*' -> s += "1"
                '+' -> s += "0"
                '-' -> s += "0"
                '.' -> s += "0"
            }
            // calculate
            val result = Expression(s).calculate()
            return if (result.isNaN())
                "0"
            else
                result.toBigDecimal().toPlainString()
        }
    }

    // ===============================

    /**
     * the nicely formatted calculation string: e.g. 4 + 2.2 - 4 / 2
     */
    internal fun getCalculationInputFormatted(): LiveData<String?> {
        return currentCalculationValueText.map {
            it?.replace(".", getDecimalSeparator(app))
        }
    }

    // ===============================

    /**
     * the values of all four currencies.
     * The active currency contains the typed input, all others are converted.
     */
    private val conversions = object : MediatorLiveData<List<CurrencyConversion>>() {
        var rates: ExchangeRates? = null
        var inputValue: String? = null
        var active: Currency? = null
        var currencies: List<Currency> = emptyList()
        var feeValue: Float? = null
        var feeEnabled: Boolean? = null

        init {
            // rates changed
            addSource(exchangeRates) { rates = it; calculate() }
            // input value changed
            addSource(currentBaseValue) { inputValue = it; calculate() }
            // active currency changed
            addSource(activeCurrency) { active = it; calculate() }
            // currency list changed
            addSource(currentCurrencies) { currencies = it; calculate() }
            // fee changed
            addSource(fee) { feeValue = it; calculate() }
            // fee got enabled/disabled
            addSource(isFeeEnabled) { feeEnabled = it; calculate() }
        }

        private fun calculate() {
            val activeCurrency = active ?: return
            val input = inputValue?.toBigDecimal()?.toDouble() ?: 0.0
            val rateList = rates?.rates
            val activeRate = rateList?.find { it.currency == activeCurrency }?.value

            value = currencies.mapNotNull { currency ->
                if (currency == activeCurrency) {
                    CurrencyConversion(
                        currency,
                        formatInputValue(inputValue, currency),
                        input
                    )
                } else {
                    val rate = rateList?.find { it.currency == currency }?.value
                        ?: return@mapNotNull null
                    val baseRate = activeRate ?: return@mapNotNull null
                    if (baseRate == 0f)
                        return@mapNotNull null
                    val converted = input.div(baseRate).times(rate).let {
                        // add fee, if enabled
                        if (feeEnabled == true && feeValue != null)
                            it + (it * (feeValue!! / 100))
                        else
                            it
                    }
                    CurrencyConversion(
                        currency,
                        formatConvertedValue(converted, currency),
                        converted
                    )
                }
            }
        }
    }

    private fun formatInputValue(value: String?, currency: Currency): SpannableStringBuilder {
        val number = (value?.toHumanReadableNumber(
            app,
            trim = isInCalculationMode(),
            decimalPlaces = if (isInCalculationMode()) 2 else null
        ) ?: "0")
        return addCurrencySymbol(number, currency)
    }

    private fun formatConvertedValue(value: Double, currency: Currency): SpannableStringBuilder {
        val number = value.toString().toHumanReadableNumber(
            app,
            trim = true,
            decimalPlaces = 2
        )
        return addCurrencySymbol(number, currency)
    }

    private fun addCurrencySymbol(number: String, currency: Currency): SpannableStringBuilder {
        val symbol = currency.symbol()

        return if (hasAppendedCurrencySymbol(app))
            SpannableStringBuilder() // 123 $
                .bold { append(number) }
                .append(if (symbol != null) " $symbol" else "")
        else
            SpannableStringBuilder() // $ 123
                .append(if (symbol != null) "$symbol " else "")
                .bold { append(number) }
    }

    /**
     * the values of all four currencies
     */
    internal fun getConversions(): LiveData<List<CurrencyConversion>> {
        return conversions
    }

    /*
     * user input **********************************************************************************
     */

    internal fun addNumber(value: String) {
        // the first number after switching rows replaces the converted value
        if (replaceInputOnNextNumber) {
            currentBaseValueText.value = if (value == "00" || value == "000") "0" else value
            currentCalculationValueText.value = null
            replaceInputOnNextNumber = false
            return
        }
        // in calculation mode: add to upper row
        if (isInCalculationMode()) {
            // last input was "0"
            if (currentCalculationValueText.value!!.split(" ").last().trim() == "0") {
                // replace that "0" with any other number
                if (value != "0" && value != "00" && value != "000")
                    currentCalculationValueText.value = currentCalculationValueText.value?.trim()?.dropLast(1)?.plus(value)
            }
            // last input was an operator: replace "00" and "000" with "0"
            else if (currentCalculationValueText.value!!.split(" ").last().isEmpty() && (value == "00" || value == "000"))
                currentCalculationValueText.value += 0
            else
                currentCalculationValueText.value += value
        }
        // else: add to lower row
        else {
            currentBaseValueText.value =
                if (currentBaseValueText.value == "0") {
                    if (value == "00" || value == "000") "0"
                    else value
                } else currentBaseValueText.value.plus(value)
        }
    }

    internal fun paste(value: Number) {
        replaceInputOnNextNumber = false
        // clear base value (but not calculation row!)
        currentBaseValueText.value = "0"
        // paste
        value.toString().forEach {
            addNumber(it.toString())
        }
    }

    internal fun addDecimal() {
        if (replaceInputOnNextNumber) {
            currentBaseValueText.value = "0"
            currentCalculationValueText.value = null
            replaceInputOnNextNumber = false
        }
        // in calculation mode: add to upper row
        if (isInCalculationMode()) {
            if (!currentCalculationValueText.value!!.substringAfterLast(" ").contains(".")) {
                // if last char is not a number: add 0
                if (currentCalculationValueText.value!!.trim().last().isDigit().not())
                    currentCalculationValueText.value += "0"
                currentCalculationValueText.value += "."
            }
        }
        // add to lower row
        else
            if (!currentBaseValueText.value!!.contains("."))
                currentBaseValueText.value += "."
    }

    internal fun delete() {
        // in calculation mode: delete from upper row
        if (isInCalculationMode()) {
            currentCalculationValueText.value = currentCalculationValueText.value!!.trim().dropLast(1)
            // if last char is a number: trim!
            if (currentCalculationValueText.value!!.trim().last().isDigit())
                currentCalculationValueText.value = currentCalculationValueText.value!!.trim()
            // if only a number is left without an operator, delete it completely
            if (!currentCalculationValueText.value!!.contains("[\\u002B\\u2212\\u00D7\\u00F7]".toRegex()))
                currentCalculationValueText.value = null
        }
        // delete from lower row
        else {
            if (replaceInputOnNextNumber) {
                currentBaseValueText.value = "0"
                replaceInputOnNextNumber = false
            } else if (currentBaseValueText.value!!.length > 1)
                currentBaseValueText.value = currentBaseValueText.value?.dropLast(1)
            else
                clear()
        }
    }

    internal fun clear() {
        currentBaseValueText.value = "0"
        currentCalculationValueText.value = null
        replaceInputOnNextNumber = false
    }

    internal fun addition() {
        addOperator("\u002B")
    }

    internal fun subtraction() {
        addOperator("\u2212")
    }

    internal fun multiplication() {
        addOperator("\u00D7")
    }

    internal fun division() {
        addOperator("\u00F7")
    }

    private fun addOperator(operator: String) {
        replaceInputOnNextNumber = false

        fun Char.isOperator(): Boolean {
            return when (this) {
                '\u002B' -> true // +
                '\u2212' -> true // -
                '\u00D7' -> true // *
                '\u00F7' -> true // /
                else -> false
            }
        }

        // in calculation mode & already has operator at end position: exchange it!
        if (isInCalculationMode() && currentCalculationValueText.value!!.trim().last().isOperator())
            currentCalculationValueText.value = currentCalculationValueText.value?.trim()?.dropLast(1) + "$operator "
        // in calculation mode & last position is '.' -> remove it and add operator
        else if (isInCalculationMode() && currentCalculationValueText.value!!.trim().last() == '.')
            currentCalculationValueText.value = currentCalculationValueText.value?.trim()?.dropLast(1) + " $operator "
        else {
            // switch to calculation mode if necessary
            if (!isInCalculationMode())
                currentCalculationValueText.value = currentBaseValueText.value
            // add operator
            currentCalculationValueText.value = currentCalculationValueText.value?.trim().plus(" $operator ")
        }
    }

    /*
     * selected currencies *************************************************************************
     */

    internal fun setCurrency(index: Int, currency: Currency) {
        val current = currentCurrencies.value?.toMutableList() ?: return
        if (index !in current.indices) return
        val old = current[index]
        // if the currency is already used in another row, swap both
        val otherIndex = current.indexOf(currency)
        if (otherIndex >= 0 && otherIndex != index)
            current[otherIndex] = old
        current[index] = currency
        selectedCurrencies.value = current
        Database(getApplication()).saveLastUsedCurrencies(current)
    }

    /**
     * Makes the given row the input row and converts the current value into it.
     */
    internal fun setActiveCurrency(currency: Currency) {
        val current = activeCurrency.value
        if (current == currency) return

        // convert the current input into the new active currency
        val rates = exchangeRates.value?.rates
        val currentRate = rates?.find { it.currency == current }?.value
        val newRate = rates?.find { it.currency == currency }?.value
        val currentValue = currentBaseValue.value?.toBigDecimal()?.toDouble() ?: 0.0
        val newValue =
            if (currentRate != null && newRate != null && currentRate != 0f)
                currentValue.div(currentRate).times(newRate)
            else
                currentValue

        currentBaseValueText.value = BigDecimal.valueOf(newValue)
            .setScale(2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
        currentCalculationValueText.value = null
        replaceInputOnNextNumber = true
        selectedActiveCurrency.value = currency
        Database(getApplication()).saveActiveCurrency(currency)
    }

    internal fun getCurrencies(): LiveData<List<Currency>> {
        return currentCurrencies
    }

    internal fun getActiveCurrency(): LiveData<Currency> {
        return activeCurrency
    }

    /*
     * helpers =====================================================================================
     */

    private fun isInCalculationMode(): Boolean {
        return currentCalculationValueText.value.isNullOrBlank().not()
    }

}
