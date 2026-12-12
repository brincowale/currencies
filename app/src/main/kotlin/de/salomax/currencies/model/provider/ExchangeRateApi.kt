package de.salomax.currencies.model.provider

import android.content.Context
import com.github.kittinunf.fuel.Fuel
import com.github.kittinunf.fuel.core.FuelError
import com.github.kittinunf.fuel.core.awaitResult
import com.github.kittinunf.fuel.moshi.moshiDeserializerOf
import com.github.kittinunf.result.Result
import com.github.kittinunf.result.map
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import de.salomax.currencies.R
import de.salomax.currencies.model.ApiProvider
import de.salomax.currencies.model.Currency
import de.salomax.currencies.model.ExchangeRates
import de.salomax.currencies.model.adapter.ExchangeRateApiRatesAdapter
import de.salomax.currencies.repository.Database

class ExchangeRateApi : ApiProvider.Api() {

    override val name = "ExchangeRate-API"

    override fun getDescriptionLong(context: Context) =
        context.getText(R.string.api_exchangeRateApi_descriptionFull)

    override fun descriptionUpdateInterval(context: Context) =
        context.getText(R.string.api_exchangeRateApi_descriptionUpdateInterval)

    override val baseUrl = "https://v6.exchangerate-api.com/v6"

    override suspend fun getRates(context: Context?): Result<ExchangeRates, FuelError> {
        val apiKey = context?.let { Database(it).getExchangeRateApiKey() }
        if (apiKey.isNullOrBlank())
            return Result.error(FuelError.wrap(Exception(context?.getString(R.string.error_no_api_key))))

        return Fuel.get(
            "$baseUrl/$apiKey/latest/${Currency.EUR.iso4217Alpha()}"
        ).awaitResult(
            moshiDeserializerOf(
                Moshi.Builder()
                    .addLast(KotlinJsonAdapterFactory())
                    .apply {
                        add(ExchangeRateApiRatesAdapter())
                    }
                    .build()
                    .adapter(ExchangeRates::class.java)
            )
        ).map { rates ->
            rates.copy(provider = ApiProvider.EXCHANGERATE_API)
        }
    }

}
