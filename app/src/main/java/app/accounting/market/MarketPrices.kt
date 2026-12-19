package app.accounting.market

import app.accounting.model.AssetClass
import java.io.IOException
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Yahoo symbol of a typed ticker: a stock as typed (uppercase), a crypto coin as "<COIN>-EUR". */
fun defaultSymbol(ticker: String, asset: AssetClass): String {
    val upper = ticker.trim().uppercase()
    return if (asset == AssetClass.CRYPTO) "$upper-EUR" else upper
}

private data class Quote(val price: BigDecimal, val currency: String)

/** Price and currency of one chart response; null when the result is missing, the error is set or the price is absent. */
private fun parseQuote(json: String): Quote? {
    return try {
        val chart = JSONObject(json).getJSONObject("chart")
        if (chart.optJSONObject("error") != null) return null
        val meta = chart.optJSONArray("result")?.optJSONObject(0)?.getJSONObject("meta") ?: return null
        val currency = meta.optString("currency").ifEmpty { return null }
        Quote(BigDecimal(meta.getString("regularMarketPrice")), currency)
    } catch (e: Exception) {
        null
    }
}

/** A symbol in a URL path: "^" and "=" are percent-encoded, spaces are %20. */
internal fun encodeSymbol(symbol: String): String = URLEncoder.encode(symbol, "UTF-8").replace("+", "%20")

private fun chartUrl(symbol: String): String =
    "https://query1.finance.yahoo.com/v8/finance/chart/${encodeSymbol(symbol)}?range=1d&interval=1d"

/** The Yahoo Finance quote page of [symbol], opened in the browser. */
fun quotePageUrl(symbol: String): String = "https://finance.yahoo.com/quote/${encodeSymbol(symbol)}/"

/** Units of [code] for 1 USD (live price of "USD<CODE>=X"), or null when it cannot be read; USD is 1. */
private suspend fun perUsd(code: String, get: suspend (String) -> String?): BigDecimal? =
    if (code == "USD") BigDecimal.ONE else parseQuote(get(chartUrl("USD${code}=X")) ?: return null)?.price?.takeIf { it.signum() > 0 }

/**
 * Cents of [symbol] in [main]: its quote, converted through the dollar (USD<CUR>=X). [perUsdOf] holds each currency read
 * once per call, so a currency is never asked twice.
 */
private suspend fun priceCents(
    symbol: String,
    main: String,
    get: suspend (String) -> String?,
    perUsdOf: MutableMap<String, BigDecimal?>,
): Long? {
    val quote = parseQuote(get(chartUrl(symbol)) ?: return null) ?: return null
    // GBp and GBX are pence: divide by 100 to get pounds.
    val pence = quote.currency == "GBp" || quote.currency == "GBX"
    val currency = if (pence) "GBP" else quote.currency
    val amount = if (pence) quote.price.movePointLeft(2) else quote.price
    val rate = if (currency == main) {
        BigDecimal.ONE
    } else {
        for (code in listOf(main, currency)) if (!perUsdOf.containsKey(code)) perUsdOf[code] = perUsd(code, get)
        val to = perUsdOf.getValue(main) ?: return null
        val from = perUsdOf.getValue(currency) ?: return null
        to.divide(from, MathContext.DECIMAL128)
    }
    return amount.multiply(rate).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact().takeIf { it > 0 }
}

/**
 * Cents in [main] per symbol: one request per distinct symbol, each currency's rate fetched at most once. A symbol that
 * fails maps to null. [get] takes a request URL and returns the body, or null on failure.
 */
suspend fun fetchPriceCents(symbols: Collection<String>, main: String, get: suspend (String) -> String? = ::httpGet): Map<String, Long?> {
    val perUsdOf = HashMap<String, BigDecimal?>()
    val result = LinkedHashMap<String, Long?>()
    for (symbol in symbols.distinct()) {
        result[symbol] = try {
            priceCents(symbol, main, get, perUsdOf)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    return result
}

/** One Yahoo search hit: the symbol to save, its name, exchange (display name) and quote type. */
data class SymbolMatch(val symbol: String, val name: String, val exchange: String, val type: String)

/** Hits of a search response: quotes of the right type with a symbol, at most 10. Null when the body is not a search result. */
private fun parseMatches(json: String, crypto: Boolean): List<SymbolMatch>? {
    return try {
        val quotes = JSONObject(json).getJSONArray("quotes")
        val types = if (crypto) setOf("CRYPTOCURRENCY") else setOf("EQUITY", "ETF", "MUTUALFUND")
        val out = mutableListOf<SymbolMatch>()
        for (i in 0 until quotes.length()) {
            val q = quotes.getJSONObject(i)
            val symbol = q.optString("symbol")
            val type = q.optString("quoteType")
            if (symbol.isEmpty() || type !in types) continue
            val name = q.optString("longname").ifEmpty { q.optString("shortname") }
            out += SymbolMatch(symbol, name, q.optString("exchDisp"), type)
            if (out.size == 10) break
        }
        out
    } catch (e: Exception) {
        null
    }
}

/**
 * Yahoo symbols matching [query] (a ticker, a name or an ISIN): null when the search fails, empty when nothing matches.
 * Stocks and ETFs when [crypto] is false, coins when true. [get] is the same GET as the chart requests.
 */
suspend fun searchSymbols(query: String, crypto: Boolean, get: suspend (String) -> String? = ::httpGet): List<SymbolMatch>? {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return emptyList()
    val body = get("https://query1.finance.yahoo.com/v1/finance/search?q=${encodeSymbol(trimmed)}&quotesCount=10&newsCount=0") ?: return null
    return parseMatches(body, crypto)
}

/** GET of [url] on Dispatchers.IO: the body on HTTP 200, otherwise null. */
suspend fun httpGet(url: String): String? = withContext(Dispatchers.IO) {
    try {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", "accounting-app")
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    } catch (e: IOException) {
        null
    }
}
