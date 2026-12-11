package app.accounting.market

import android.content.Context
import app.accounting.model.AssetClass

/**
 * The Yahoo symbol the user set for a ticker, in SharedPreferences "market_symbols" (key = the uppercase ticker).
 * shortcut: market symbols live in prefs, not in the backup; move to a table if users ask
 */
object MarketSymbols {
    private const val PREFS = "market_symbols"

    /** The symbol used for [ticker]: the user's symbol if set, else [defaultSymbol]. */
    fun symbolFor(context: Context, ticker: String, asset: AssetClass): String =
        userSymbol(context, ticker) ?: defaultSymbol(ticker, asset)

    fun userSymbol(context: Context, ticker: String): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ticker.trim().uppercase(), null)

    /** Stores [symbol] for [ticker]; null removes the user's symbol, so the default applies again. */
    fun set(context: Context, ticker: String, symbol: String?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        val key = ticker.trim().uppercase()
        if (symbol == null) prefs.remove(key) else prefs.putString(key, symbol)
        prefs.apply()
    }
}

/** A typed symbol as it is stored: trimmed and uppercase. Blank gives null, which means the default symbol. */
fun normalizeMarketSymbol(input: String): String? = input.trim().uppercase().ifEmpty { null }
