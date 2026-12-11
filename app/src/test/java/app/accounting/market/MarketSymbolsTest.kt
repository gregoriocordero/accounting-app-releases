package app.accounting.market

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The symbol the user types in the Market symbol dialog: trimmed and uppercase, blank means the default. Synthetic data only. */
class MarketSymbolsTest {
    @Test
    fun typedSymbolIsTrimmedAndUppercase() {
        assertEquals("ABC.DE", normalizeMarketSymbol("  abc.de "))
        assertEquals("BTC-EUR", normalizeMarketSymbol("btc-eur"))
    }

    @Test
    fun blankMeansNoUserSymbol() {
        assertNull(normalizeMarketSymbol(""))
        assertNull(normalizeMarketSymbol("   "))
    }
}
