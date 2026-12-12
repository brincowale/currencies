package de.salomax.currencies.repository

import android.content.Context
import com.github.kittinunf.fuel.core.FuelError
import com.github.kittinunf.fuel.core.FuelManager
import com.github.kittinunf.fuel.core.interceptors.LogRequestInterceptor
import com.github.kittinunf.fuel.core.interceptors.LogResponseInterceptor
import com.github.kittinunf.result.Result
import de.salomax.currencies.BuildConfig
import de.salomax.currencies.model.ApiProvider
import de.salomax.currencies.model.ExchangeRates

object ExchangeRatesService {

    init {
        if (BuildConfig.DEBUG) {
            FuelManager.instance.addRequestInterceptor { LogRequestInterceptor(it) }
            FuelManager.instance.addResponseInterceptor { LogResponseInterceptor(it) }
        }
    }

    /**
     * Get all the current exchange rates from the api provider. Base will be Euro.
     */
    suspend fun getRates(
        apiProvider: ApiProvider,
        context: Context? = null
    ): Result<ExchangeRates, FuelError> {
        return apiProvider.getRates(context)
    }

}
