package app.accounting.market

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TreeMap
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/** Units of a currency for 1 USD on one day (the day's close; today's is the live price). */
data class DayRate(val date: LocalDate, val perUsd: Double)

/**
 * Daily rates of [currency] per USD from [from] to [today] (Yahoo symbol "USD<CUR>=X"), one per day in date order.
 * Null when the request fails or the body is not a chart in [currency]; empty when it has no usable close.
 * [get] takes a request URL and returns the body, or null on failure.
 */
suspend fun fetchUsdRates(
    currency: String,
    from: LocalDate,
    today: LocalDate,
    get: suspend (String) -> String? = ::httpGet,
): List<DayRate>? {
    if (currency == "USD") return emptyList()
    val period1 = from.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
    val period2 = today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
    val url = "https://query1.finance.yahoo.com/v8/finance/chart/${encodeSymbol("USD${currency}=X")}" +
        "?interval=1d&period1=$period1&period2=$period2"
    val body = try {
        get(url)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
    return body?.let { parseDayRates(it, currency, today) }
}

/**
 * Bars are read in the exchange zone: a London bar starts at midnight London, which is 23:00 UTC the day before in summer.
 * A later bar of the same day wins. A live bar is the bar stamped with meta.regularMarketTime at a time other than midnight:
 * it is the price of now, not a close. It is used only as today's rate; a live bar of another day is skipped, so a
 * weekend's live price never becomes that day's close. Today's live price (meta.regularMarketPrice) is used when there is
 * no bar of today and the market time is today.
 */
private fun parseDayRates(json: String, currency: String, today: LocalDate): List<DayRate>? {
    return try {
        val result = JSONObject(json).getJSONObject("chart").optJSONArray("result")?.optJSONObject(0) ?: return null
        val meta = result.getJSONObject("meta")
        if (meta.optString("currency") != currency) return null
        val zone = ZoneId.of(meta.getString("exchangeTimezoneName"))
        val liveStamp = if (meta.has("regularMarketTime")) meta.getLong("regularMarketTime") else null
        val days = TreeMap<LocalDate, Double>()
        var liveBar: Double? = null
        val stamps = result.optJSONArray("timestamp")
        val closes = result.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)?.optJSONArray("close")
        if (stamps != null && closes != null) {
            for (i in 0 until minOf(stamps.length(), closes.length())) {
                if (closes.isNull(i)) continue
                val close = closes.optDouble(i)
                if (close <= 0) continue
                val stamp = stamps.getLong(i)
                val at = Instant.ofEpochSecond(stamp).atZone(zone)
                if (stamp == liveStamp && at.toLocalTime() != LocalTime.MIDNIGHT) {
                    if (at.toLocalDate() == today) liveBar = close
                } else {
                    days[at.toLocalDate()] = close
                }
            }
        }
        if (!days.containsKey(today)) {
            val live = liveBar ?: meta.optDouble("regularMarketPrice").takeIf { it > 0 && liveStamp != null &&
                Instant.ofEpochSecond(liveStamp).atZone(zone).toLocalDate() == today }
            if (live != null) days[today] = live
        }
        days.map { (date, perUsd) -> DayRate(date, perUsd) }
    } catch (e: Exception) {
        null
    }
}

/**
 * Currencies offered for accounts. Checked against Yahoo on 2026-12-18: each USD<CUR>=X answers with closes in that currency.
 * BGN (404), BAM and GEL (one day of history only) are left out.
 */
val CURRENCY_CODES: List<String> = listOf(
    "EUR", "USD", "GBP", "CHF", "JPY", "CAD", "AUD", "NZD", "SEK", "NOK", "DKK", "ISK", "PLN", "CZK", "HUF", "RON",
    "TRY", "UAH", "RSD", "ALL", "MDL", "MKD", "ILS", "AED", "SAR", "QAR", "EGP", "MAD", "ZAR", "KES", "NGN", "GHS",
    "INR", "PKR", "BDT", "LKR", "NPR", "CNY", "HKD", "TWD", "KRW", "SGD", "MYR", "THB", "IDR", "PHP", "VND", "KZT",
    "MXN", "BRL", "ARS", "CLP", "COP", "PEN", "UYU", "DOP", "CRC", "GTQ", "BOB", "PYG", "RUB",
)
