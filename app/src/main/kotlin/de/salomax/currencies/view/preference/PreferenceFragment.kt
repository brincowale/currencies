package de.salomax.currencies.view.preference

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import de.salomax.currencies.BuildConfig
import de.salomax.currencies.R
import de.salomax.currencies.model.ApiProvider
import de.salomax.currencies.util.toHumanReadableNumber
import de.salomax.currencies.viewmodel.preference.PreferenceViewModel
import de.salomax.currencies.widget.EditTextSwitchPreference
import de.salomax.currencies.widget.LongSummaryPreference
import java.util.Calendar

@Suppress("unused")
class PreferenceFragment: PreferenceFragmentCompat() {

    private lateinit var viewModel: PreferenceViewModel

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.fitsSystemWindows = true
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs, rootKey)
        viewModel = ViewModelProvider(this)[PreferenceViewModel::class.java]

        // transaction fee
        val feePreference = findPreference<EditTextSwitchPreference>(getString(R.string.fee_key))
        feePreference?.setOnPreferenceChangeListener { _, newValue ->
            // fee amount changed
            if (newValue is String)
                try {
                    viewModel.setFee(
                        if (newValue.isEmpty()) 0f
                        else newValue.toFloat()
                    )
                } catch (e: NumberFormatException) {
                    viewModel.setFee(0f)
                }
            // fee enabled/disabled
            else if (newValue is Boolean)
                viewModel.setFeeEnabled(newValue)
            true
        }
        viewModel.getFee().observe(this) {
            feePreference?.summary = it.toHumanReadableNumber(requireContext(), showPositiveSign = true, suffix = "%")
            feePreference?.text = it.toString()
        }

        // -------------------------------------------------------------------------------------

        // theme
        findPreference<ListPreference>(getString(R.string.theme_key))?.apply {
            setOnPreferenceChangeListener { _, newValue ->
                viewModel.setTheme(newValue.toString().toInt())
                true
            }
        }

        // pure black
        findPreference<SwitchPreferenceCompat>(getString(R.string.pure_black_key))?.apply {
            setOnPreferenceChangeListener { _, newValue ->
                viewModel.setPureBlackEnabled(newValue.toString().toBoolean())
                true
            }
        }

        // language
        findPreference<LanguagePickerPreference>(getString(R.string.language_key))?.apply {
            // listen for changes
            setOnPreferenceChangeListener { _, newValue ->
                viewModel.setLanguage(newValue.toString())
                true
            }
        }

        // -------------------------------------------------------------------------------------

        // ExchangeRate-API: API Key
        val exchangeRateApiKeyPreference = findPreference<EditTextPreference>(getString(R.string.api_exchangeRateApi_id_key))
        exchangeRateApiKeyPreference?.apply {
            setOnPreferenceChangeListener { _, newValue ->
                viewModel.setExchangeRateApiKey(newValue.toString().trim())
                true
            }
            dialogMessage = getText(R.string.api_exchangeRateApi_api_key_message)
        }
        viewModel.getExchangeRateApiKey().observe(this) { id ->
            exchangeRateApiKeyPreference?.summaryProvider = Preference.SummaryProvider<EditTextPreference> {
                if (id.isNullOrBlank()) getText(R.string.api_exchangeRateApi_api_key_missing)
                else id
            }
        }
        // api provider info
        val provider = ApiProvider.EXCHANGERATE_API
        findPreference<LongSummaryPreference>(getString(R.string.key_apiProvider))?.apply {
            title = resources.getString(R.string.api_about_title, provider.getName())
            summary = provider.getDescriptionLong(requireContext())
        }
        findPreference<LongSummaryPreference>(getString(R.string.key_refreshPeriod))?.summary =
            provider.getDescriptionUpdateInterval(requireContext())

        // -------------------------------------------------------------------------------------

        // open source code repo
        findPreference<Preference>(getString(R.string.sourcecode_key))?.apply {
            setOnPreferenceClickListener {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/sal0max/currencies")
                    )
                )
                true
            }
        }

        // donate
        findPreference<Preference>(getString(R.string.donate_key))?.apply {
            // hide for Play Store - Google is a cunt
            @Suppress("KotlinConstantConditions")
            isVisible = when (BuildConfig.FLAVOR) {
                "play" -> false
                "fdroid" -> true
                else -> true
            }
            // go to PayPal, when clicked
            setOnPreferenceClickListener {
                startActivity(createIntent("https://www.paypal.com/donate?hosted_button_id=2JCY7E99V9DGC"))
                true
            }
        }

        // rate
        findPreference<Preference>(getString(R.string.rate_key))?.apply {
            // hide for F-Droid - no rating mechanism there
            @Suppress("KotlinConstantConditions")
            isVisible = when (BuildConfig.FLAVOR) {
                "play" -> true
                else -> false
            }
            // open play store
            setOnPreferenceClickListener {
                // play store
                try {
                    startActivity(createIntent("market://details?id=de.salomax.currencies"))
                }
                // browser
                catch (e: ActivityNotFoundException) {
                    startActivity(createIntent("https://play.google.com/store/apps/details?id=de.salomax.currencies"))
                }
                true
            }
        }

        // -------------------------------------------------------------------------------------

        // changelog
        findPreference<Preference>(getString(R.string.changelog_key))?.apply {
            setOnPreferenceClickListener {
                ChangelogDialog().show(childFragmentManager, null)
                true
            }
        }

        // about
        findPreference<Preference>(getString(R.string.version_key))?.apply {
            title = BuildConfig.VERSION_NAME
            summary = getString(R.string.version_summary, Calendar.getInstance().get(Calendar.YEAR).toString())
        }
    }

    private fun createIntent(url: String): Intent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NO_HISTORY
                    or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                    or Intent.FLAG_ACTIVITY_NEW_DOCUMENT
        )
        return intent
    }

}
