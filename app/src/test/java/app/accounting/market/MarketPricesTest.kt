package app.accounting.market

import app.accounting.model.AssetClass
import java.net.URLDecoder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Synthetic chart responses in the shape of the Yahoo chart endpoint. */
@RunWith(RobolectricTestRunner::class)
class MarketPricesTest {

    private fun chart(currency: String, price: String) =
        """{"chart":{"result":[{"meta":{"currency":"$currency","symbol":"X","regularMarketPrice":$price},"timestamp":[1]}],"error":null}}"""

    private val notFound = """{"chart":{"result":null,"error":{"code":"Not Found","description":"No data found"}}}"""

    /** Fake network: answers by decoded symbol and records every request URL. */
    private fun fake(answers: Map<String, String?>, calls: MutableList<String>): suspend (String) -> String? = { url ->
        calls += url
        val symbol = URLDecoder.decode(url.substringAfter("/chart/").substringBefore("?"), "UTF-8")
        answers[symbol]
    }

    @Test
    fun eurQuoteIsKeptAsCents() = runBlocking {
        val result = fetchEurCents(listOf("VWCE.DE"), fake(mapOf("VWCE.DE" to chart("EUR", "165.25")), mutableListOf()))
        assertEquals(mapOf("VWCE.DE" to 16525L), result)
    }

    @Test
    fun usdQuoteIsConvertedWithFxRate() = runBlocking {
        val answers = mapOf("AAPL" to chart("USD", "200.00"), "USDEUR=X" to chart("EUR", "0.9276"))
        val result = fetchEurCents(listOf("AAPL"), fake(answers, mutableListOf()))
        // 200.00 * 0.9276 = 185.52 EUR
        assertEquals(mapOf("AAPL" to 18552L), result)
    }

    @Test
    fun gbpencePenceAreDividedByHundredBeforeFxRate() = runBlocking {
        val answers = mapOf("VOD.L" to chart("GBp", "115.5"), "GBPEUR=X" to chart("EUR", "1.1500"))
        val result = fetchEurCents(listOf("VOD.L"), fake(answers, mutableListOf()))
        // 115.5 pence = 1.155 GBP; 1.155 * 1.15 = 1.32825 EUR
        assertEquals(mapOf("VOD.L" to 133L), result)
    }

    @Test
    fun unknownSymbolWithErrorShapeIsNull() = runBlocking {
        val result = fetchEurCents(listOf("ZZZZNOTREAL"), fake(mapOf("ZZZZNOTREAL" to notFound), mutableListOf()))
        assertEquals(mapOf<String, Long?>("ZZZZNOTREAL" to null), result)
    }

    @Test
    fun networkFailureIsNullAndNeverThrows() = runBlocking {
        val failing: suspend (String) -> String? = { throw java.io.IOException("offline") }
        assertEquals(mapOf<String, Long?>("AAPL" to null), fetchEurCents(listOf("AAPL"), failing))
        val nothing: suspend (String) -> String? = { null }
        assertEquals(mapOf<String, Long?>("AAPL" to null), fetchEurCents(listOf("AAPL"), nothing))
    }

    @Test
    fun fxRateIsFetchedOnceForTwoUsdSymbols() = runBlocking {
        val calls = mutableListOf<String>()
        val answers = mapOf(
            "AAPL" to chart("USD", "100"),
            "MSFT" to chart("USD", "50"),
            "USDEUR=X" to chart("EUR", "0.5"),
        )
        val result = fetchEurCents(listOf("AAPL", "MSFT", "AAPL"), fake(answers, calls))
        assertEquals(mapOf("AAPL" to 5000L, "MSFT" to 2500L), result)
        assertEquals(1, calls.count { it.contains("USDEUR%3DX") })
        // Each distinct symbol is requested once: two quotes plus one FX rate.
        assertEquals(3, calls.size)
    }

    @Test
    fun cryptoDefaultSymbolIsCoinDashEur() {
        assertEquals("BTC-EUR", defaultSymbol(" btc ", AssetClass.CRYPTO))
        assertEquals("AAPL", defaultSymbol(" aapl ", AssetClass.STOCK))
        assertEquals("VWCE.DE", defaultSymbol("vwce.de", AssetClass.STOCK))
    }

    @Test
    fun priceRoundingToZeroCentsIsNull() = runBlocking {
        val answers = mapOf("TINY.DE" to chart("EUR", "0.004"), "ZERO.DE" to chart("EUR", "0"))
        val result = fetchEurCents(listOf("TINY.DE", "ZERO.DE"), fake(answers, mutableListOf()))
        assertEquals(mapOf<String, Long?>("TINY.DE" to null, "ZERO.DE" to null), result)
    }

    @Test
    fun missingPriceIsNull() = runBlocking {
        val noPrice = """{"chart":{"result":[{"meta":{"currency":"EUR"}}],"error":null}}"""
        val result = fetchEurCents(listOf("NOPRICE.DE"), fake(mapOf("NOPRICE.DE" to noPrice), mutableListOf()))
        assertNull(result["NOPRICE.DE"])
    }
}
