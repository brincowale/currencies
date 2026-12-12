package de.salomax.currencies.model

import android.content.Context
import com.github.kittinunf.fuel.core.FuelError
import com.github.kittinunf.result.Result
import com.squareup.moshi.JsonClass
import de.salomax.currencies.model.provider.ExchangeRateApi

@JsonClass(generateAdapter = false) // see https://stackoverflow.com/a/64085370/421140
enum class ApiProvider(
    val id: Int, // safer ordinal; DON'T CHANGE!
    private val implementation: Api
) {
    EXCHANGERATE_API(8, ExchangeRateApi());

    companion object {
        fun fromId(value: Int): ApiProvider =
            entries.firstOrNull { it.id == value } ?: EXCHANGERATE_API
    }

    fun getName(): CharSequence =
        this.implementation.name

    fun getDescriptionLong(context: Context): CharSequence =
        this.implementation.getDescriptionLong(context)

    fun getDescriptionUpdateInterval(context: Context): CharSequence =
        this.implementation.descriptionUpdateInterval(context)

    suspend fun getRates(context: Context?): Result<ExchangeRates, FuelError> =
        this.implementation.getRates(context)

    abstract class Api {
        abstract val name: String
        abstract fun getDescriptionLong(context: Context): CharSequence
        abstract fun descriptionUpdateInterval(context: Context): CharSequence

        abstract val baseUrl: String
        abstract suspend fun getRates(context: Context?): Result<ExchangeRates, FuelError>
    }

}
