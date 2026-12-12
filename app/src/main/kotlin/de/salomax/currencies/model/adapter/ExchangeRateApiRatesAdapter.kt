package de.salomax.currencies.model.adapter

import com.squareup.moshi.FromJson
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.ToJson
import de.salomax.currencies.model.ApiProvider
import de.salomax.currencies.model.Currency
import de.salomax.currencies.model.ExchangeRates
import de.salomax.currencies.model.Rate
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Parses the response of https://www.exchangerate-api.com/
 *
 * Example:
 * {
 *   "result": "success",
 *   "time_last_update_unix": 1585267200,
 *   "time_next_update_unix": 1585353600,
 *   "base_code": "EUR",
 *   "conversion_rates": { "EUR": 1, "USD": 1.0964, ... }
 * }
 */
@Suppress("unused", "UNUSED_PARAMETER")
internal class ExchangeRateApiRatesAdapter {

    @Synchronized
    @FromJson
    @Throws(IOException::class)
    fun fromJson(reader: JsonReader): ExchangeRates {
        val rates = mutableListOf<Rate>()
        var base: Currency? = null
        var date: LocalDate? = null
        var nextUpdate: Long? = null
        var lastUpdate: Long? = null
        var result: String? = null
        var errorType: String? = null

        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT)
            return ExchangeRates(false, "Invalid response", null, null, null)

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "result" -> result = reader.nextString()
                "error-type" -> errorType = reader.nextString()
                "base_code" -> base = Currency.fromString(reader.nextString())
                "time_last_update_unix" -> {
                    val timestamp = reader.nextLong()
                    lastUpdate = timestamp
                    date = Instant.ofEpochSecond(timestamp)
                        .atZone(ZoneOffset.UTC)
                        .toLocalDate()
                }
                "time_next_update_unix" -> nextUpdate = reader.nextLong()
                "conversion_rates" -> {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        val name = Currency.fromString(reader.nextName())
                        val value = reader.nextDouble().toFloat()
                        if (name != null)
                            rates.add(Rate(name, value))
                    }
                    reader.endObject()
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        // also add Faroese króna (same as Danish krone) if it isn't already there - I simply like it!
        if (rates.find { it.currency == Currency.FOK } == null)
            rates.find { it.currency == Currency.DKK }?.value?.let { dkk ->
                rates.add(Rate(Currency.FOK, dkk))
            }

        val success = result == "success" && rates.isNotEmpty()

        return ExchangeRates(
            success = success,
            error = if (success) null else (errorType ?: "Unknown error"),
            base = base ?: Currency.EUR,
            date = date,
            rates = if (success) rates else null,
            provider = ApiProvider.EXCHANGERATE_API,
            nextUpdate = nextUpdate,
            lastUpdate = lastUpdate
        )
    }

    @Synchronized
    @ToJson
    @Throws(IOException::class)
    fun toJson(writer: JsonWriter, value: ExchangeRates) {
        writer.nullValue()
    }

}
