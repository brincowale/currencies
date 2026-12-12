package de.salomax.currencies.view.main

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.format.DateFormat
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.AdapterView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatImageButton
import androidx.core.text.HtmlCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.google.android.material.color.MaterialColors
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import de.salomax.currencies.R
import de.salomax.currencies.model.Currency
import de.salomax.currencies.model.Rate
import de.salomax.currencies.util.getDecimalSeparator
import de.salomax.currencies.util.getLocale
import de.salomax.currencies.util.toHumanReadableNumber
import de.salomax.currencies.view.BaseActivity
import de.salomax.currencies.view.main.spinner.SearchableSpinner
import de.salomax.currencies.view.preference.PreferenceActivity
import de.salomax.currencies.viewmodel.main.CurrencyConversion
import de.salomax.currencies.viewmodel.main.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

class MainActivity : BaseActivity() {

    private lateinit var viewModel: MainViewModel

    private lateinit var refreshIndicator: LinearProgressIndicator
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private var menuItemRefresh: MenuItem? = null

    private lateinit var tvCalculations: TextView
    private lateinit var rowsContainer: LinearLayout
    private lateinit var tvInfoConversion: TextView
    private lateinit var tvInfoDate: TextView
    private lateinit var tvFee: TextView
    private var errorSnackbar: Snackbar? = null

    private val currencyRows = mutableListOf<CurrencyRow>()
    private var latestConversions: Map<Currency, CurrencyConversion> = emptyMap()

    private data class CurrencyRow(
        val root: View,
        val spinner: SearchableSpinner,
        val text: TextView,
        var index: Int,
        var currency: Currency? = null
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // general layout
        setContentView(R.layout.activity_main)
        title = null

        // model
        this.viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        // views
        this.refreshIndicator = findViewById(R.id.refreshIndicator)
        this.swipeRefresh = findViewById(R.id.swipeRefresh)
        this.tvCalculations = findViewById(R.id.textCalculations)
        this.rowsContainer = findViewById(R.id.rowsContainer)
        this.tvInfoConversion = findViewById(R.id.textInfoConversion)
        this.tvInfoDate = findViewById(R.id.textInfoDate)
        this.tvFee = findViewById(R.id.textFee)

        // swipe-to-refresh: color scheme (not accessible in xml)
        swipeRefresh.setColorSchemeColors(MaterialColors.getColor(this, R.attr.colorOnPrimary, null))
        swipeRefresh.setProgressBackgroundColorSchemeColor(MaterialColors.getColor(this, R.attr.colorPrimary, null))

        // listeners & stuff
        setListeners()

        // heavy lifting
        observe()

        // foldable devices
        prepareFoldableLayoutChanges()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        this.menuItemRefresh = menu.findItem(R.id.refresh)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.settings -> {
                startActivity(Intent(this, PreferenceActivity().javaClass))
                true
            }
            R.id.refresh -> {
                viewModel.forceUpdateExchangeRate()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun setListeners() {
        // long click on delete
        findViewById<View>(R.id.keypad).findViewById<AppCompatImageButton>(R.id.btn_delete)
            .setOnLongClickListener {
                viewModel.clear()
                true
            }
        // decimal button: use correct char for the current locale
        findViewById<TextView>(R.id.btn_decimal).text = getDecimalSeparator(this)

        // swipe to refresh
        swipeRefresh.setOnRefreshListener {
            // update
            viewModel.forceUpdateExchangeRate()
            swipeRefresh.isRefreshing = false
        }
    }

    private fun showApiKeyDialog() {
        val layout = layoutInflater.inflate(R.layout.preference_dialog_api_key, null)
        layout.findViewById<TextView>(android.R.id.message).text =
            getString(R.string.api_exchangeRateApi_api_key_message)
        val input = layout.findViewById<EditText>(android.R.id.edit)
        input.setText(viewModel.getExchangeRateApiKey().orEmpty())
        input.setSelection(input.text.length)

        AlertDialog.Builder(this)
            .setTitle(R.string.api_exchangeRateApi_api_key_title)
            .setView(layout)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                viewModel.setExchangeRateApiKey(input.text.toString().trim())
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun copyToClipboard(copyText: String) {
        // copy
        val clipboard: ClipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(null, copyText))
        // notify
        HtmlCompat.fromHtml(
            getString(R.string.copied_to_clipboard, copyText),
            HtmlCompat.FROM_HTML_MODE_LEGACY
        ).let {
            Snackbar.make(this, findViewById(R.id.snackbar_top_position), it, Snackbar.LENGTH_SHORT)
                .setBackgroundTint(MaterialColors.getColor(this, R.attr.colorPrimary, null))
                .setTextColor(MaterialColors.getColor(this, R.attr.colorOnPrimary, null))
                .show()
        }
    }

    private fun observe() {
        //
        viewModel.ratesInformationFooter.observe(this) {
            tvInfoConversion.text = it
        }

        //exchange rates changed
        viewModel.getExchangeRates().observe(this) {
            // date
            it?.let { it ->
                val date = it.date
                val dateString =
                    if (it.lastUpdate != null) {
                        // use the phone's time zone and time format (12/24h)
                        val millis = it.lastUpdate * 1000
                        val datePart = DateFormat.getDateFormat(this).format(Date(millis))
                        val timePart = DateFormat.getTimeFormat(this).format(Date(millis))
                        "$datePart, $timePart".replace("\u200F", "")
                    } else
                        date
                            ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(getLocale(this)))
                            ?.replace("\u200F", "") // remove rtl-mark (fixes broken arab date)
                val providerString = it.provider?.getName()

                // show rate age and rate source
                tvInfoDate.text =
                    if (dateString != null && providerString != null)
                        HtmlCompat.fromHtml(
                            getString(
                                R.string.info_date_latest,
                                dateString,
                                providerString
                            ),
                            HtmlCompat.FROM_HTML_MODE_LEGACY
                        )
                    else
                        null

                // paint text in red in case the data is old (at least 3 days)
                listOf(tvInfoDate, tvInfoConversion).forEach { tv ->
                    tv.setTextColor(
                        if (date?.isBefore(LocalDate.now().minusDays(3)) == true)
                            MaterialColors.getColor(this, R.attr.colorError, null)
                        else
                            getTextColorSecondary()
                    )
                }
            }
            // rates
            currencyRows.forEach { row -> row.spinner.setRates(it?.rates) }
        }

        // something bad happened
        viewModel.getError().observe(this) { message ->
            errorSnackbar?.dismiss()
            errorSnackbar = null
            message?.let {
                val snackbar = Snackbar.make(
                    this,
                    findViewById(R.id.snackbar_top_position),
                    HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_LEGACY),
                    Snackbar.LENGTH_INDEFINITE
                )
                snackbar.setBackgroundTint(MaterialColors.getColor(this, R.attr.colorError, null))
                snackbar.setTextColor(MaterialColors.getColor(this, R.attr.colorOnError, null))
                snackbar.setActionTextColor(MaterialColors.getColor(this, R.attr.colorOnError, null))
                snackbar.setAction(R.string.set_api_key) {
                    snackbar.dismiss()
                    showApiKeyDialog()
                }
                snackbar.setTextMaxLines(20)
                // tapping the banner itself opens the API key dialog as well
                snackbar.view.setOnClickListener {
                    snackbar.dismiss()
                    showApiKeyDialog()
                }
                errorSnackbar = snackbar
                snackbar.show()
            }
        }

        // rates are updating
        viewModel.isUpdating().observe(this) { isRefreshing ->
            refreshIndicator.visibility = if (isRefreshing) View.VISIBLE else View.GONE
            // disable manual refresh, while refreshing
            swipeRefresh.isEnabled = isRefreshing.not()
            menuItemRefresh?.isEnabled = isRefreshing.not()
        }

        // calculation input changed
        viewModel.getCalculationInputFormatted().observe(this) {
            tvCalculations.text = it
        }

        // currency list changed
        viewModel.getCurrencies().observe(this) { currencies ->
            renderCurrencyRows(currencies)
        }
        // converted values changed
        viewModel.getConversions().observe(this) { conversions ->
            latestConversions = conversions.associateBy { it.currency }
            updateCurrencyValues()
        }
        // active input row changed
        viewModel.getActiveCurrency().observe(this) { currency ->
            updateActiveCurrency(currency)
        }

        // fee changed
        viewModel.isFeeEnabled().observe(this) {
            tvFee.visibility = if (it) View.VISIBLE else View.GONE
        }
        viewModel.getFee().observe(this) {
            tvFee.text = it.toHumanReadableNumber(this, showPositiveSign = true, suffix = "%")
            tvFee.setTextColor(
                if (it >= 0) MaterialColors.getColor(this, R.attr.colorError, null)
                else MaterialColors.getColor(this, R.attr.colorPrimary, null)
            )
        }

    }

    private fun renderCurrencyRows(currencies: List<Currency>) {
        // remove surplus rows
        while (currencyRows.size > currencies.size) {
            val row = currencyRows.removeAt(currencyRows.lastIndex)
            rowsContainer.removeView(row.root)
        }
        // add missing rows
        while (currencyRows.size < currencies.size) {
            val root = layoutInflater.inflate(R.layout.row_conversion, rowsContainer, false)
            val row = CurrencyRow(
                root = root,
                spinner = root.findViewById(R.id.spinnerConversion),
                text = root.findViewById(R.id.textConversion),
                index = currencyRows.size
            )
            // tap a row (or its value) to use it as the input row
            val activate = View.OnClickListener {
                row.currency?.let { viewModel.setActiveCurrency(it) }
            }
            root.setOnClickListener(activate)
            row.text.setOnClickListener(activate)
            root.findViewById<View>(R.id.scrollConversion).setOnClickListener(activate)
            row.spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    if (position != -1 && parent?.adapter?.isEmpty != true) {
                        val rate = parent?.adapter?.getItem(position) as Rate?
                        val current = viewModel.getCurrencies().value
                        if (rate != null &&
                            current != null &&
                            row.index in current.indices &&
                            current[row.index] != rate.currency
                        )
                            viewModel.setCurrency(row.index, rate.currency)
                    }
                }
            }
            // long click copies the value
            row.text.setOnLongClickListener {
                copyToClipboard(row.text.text.toString())
                true
            }
            row.spinner.setRates(viewModel.getExchangeRates().value?.rates)
            rowsContainer.addView(root)
            currencyRows.add(row)
        }
        // update rows
        currencyRows.forEachIndexed { index, row ->
            row.index = index
            val currency = currencies[index]
            row.currency = currency
            row.spinner.setSelection(currency)
        }
        updateActiveCurrency(viewModel.getActiveCurrency().value)
        updateCurrencyValues()
    }

    private fun updateCurrencyValues() {
        currencyRows.forEach { row ->
            val value = row.currency?.let { latestConversions[it]?.value }
            row.text.text = value ?: ""
        }
    }

    private fun updateActiveCurrency(currency: Currency?) {
        val activeColor = MaterialColors.getColor(this, R.attr.colorPrimary, Color.WHITE)
        val inactiveColor = MaterialColors.getColor(this, android.R.attr.textColorPrimary, Color.WHITE)
        currencyRows.forEach { row ->
            row.text.setTextColor(
                if (row.currency == currency) activeColor else inactiveColor
            )
        }
    }

    private fun getTextColorSecondary(): Int {
        val attrs = intArrayOf(android.R.attr.textColorSecondary)
        val a = theme.obtainStyledAttributes(R.style.AppTheme, attrs)
        val color = a.getColor(0, Color.TRANSPARENT)
        a.recycle()
        return color
    }

    /*
     * keyboard: number input
     */
    fun numberEvent(view: View) {
        viewModel.addNumber((view as AppCompatButton).text.toString())
    }

    /*
     * keyboard: add decimal point
     */
    fun decimalEvent(@Suppress("UNUSED_PARAMETER") view: View) {
        viewModel.addDecimal()
    }

    /*
     * keyboard: delete
     */
    fun deleteEvent(@Suppress("UNUSED_PARAMETER") view: View) {
        viewModel.delete()
    }

    /*
     * keyboard: do some calculations
     */
    fun calculationEvent(view: View) {
        when ((view as AppCompatButton).text.toString()) {
            "+" -> viewModel.addition()
            "−" -> viewModel.subtraction()
            "×" -> viewModel.multiplication()
            "÷" -> viewModel.division()
        }
    }

    // capture hardware keyboard input
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // IMPORTANT: can't work with simple keyCodes here, as depending on the keyboard
        // configuration, wrong values will be returned (e.g. KEYCODE_8 instead of KEYCODE_PLUS).
        val key = event?.keyCharacterMap?.get(keyCode, event.metaState)?.let { Char(it) }
        when (key) {
            // numbers
            '0' -> viewModel.addNumber("0")
            '1' -> viewModel.addNumber("1")
            '2' -> viewModel.addNumber("2")
            '3' -> viewModel.addNumber("3")
            '4' -> viewModel.addNumber("4")
            '5' -> viewModel.addNumber("5")
            '6' -> viewModel.addNumber("6")
            '7' -> viewModel.addNumber("7")
            '8' -> viewModel.addNumber("8")
            '9' -> viewModel.addNumber("9")
            // decimal
            '.' -> viewModel.addDecimal()
            ',' -> viewModel.addDecimal()
            // operators
            '+' -> viewModel.addition()
            '-' -> viewModel.subtraction()
            '*' -> viewModel.multiplication()
            '/' -> viewModel.division()
            else ->
                // delete
                when (keyCode) {
                    KeyEvent.KEYCODE_DEL -> viewModel.delete()
                    @SuppressLint("GestureBackNavigation")
                    KeyEvent.KEYCODE_BACK -> super.onBackPressedDispatcher.onBackPressed()
                    else -> return false
                }
        }
        return true
    }

    private fun prepareFoldableLayoutChanges() {
        lifecycleScope.launch(Dispatchers.Main) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker.getOrCreate(this@MainActivity)
                    .windowLayoutInfo(this@MainActivity)
                    .collect { newLayoutInfo ->
                        newLayoutInfo.displayFeatures.filterIsInstance(FoldingFeature::class.java)
                            .firstOrNull ()?.let { foldingFeature ->
                                // flat
                                if (foldingFeature.state == FoldingFeature.State.FLAT) {
                                    // portrait
                                    if (resources.configuration.screenHeightDp >= resources.configuration.screenWidthDp)
                                        findViewById<LinearLayout>(R.id.main_root).orientation = LinearLayout.VERTICAL
                                    // landscape
                                    else
                                        findViewById<LinearLayout>(R.id.main_root).orientation = LinearLayout.HORIZONTAL
                                }
                                // half & portrait
                                else if (foldingFeature.orientation == FoldingFeature.Orientation.VERTICAL)
                                    findViewById<LinearLayout>(R.id.main_root).orientation = LinearLayout.HORIZONTAL
                                // half & landscape
                                else
                                    findViewById<LinearLayout>(R.id.main_root).orientation = LinearLayout.VERTICAL
                            }
                    }
            }
        }
    }

}
