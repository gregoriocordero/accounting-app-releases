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
        val result = fetchPriceCents(listOf("VWCE.DE"), "EUR", fake(mapOf("VWCE.DE" to chart("EUR", "165.25")), mutableListOf()))
        assertEquals(mapOf("VWCE.DE" to 16525L), result)
    }

    @Test
    fun usdQuoteIsConvertedWithFxRate() = runBlocking {
        val answers = mapOf("AAPL" to chart("USD", "200.00"), "USDEUR=X" to chart("EUR", "0.9276"))
        val result = fetchPriceCents(listOf("AAPL"), "EUR", fake(answers, mutableListOf()))
        // 200.00 * 0.9276 = 185.52 EUR
        assertEquals(mapOf("AAPL" to 18552L), result)
    }

    @Test
    fun gbpencePenceAreDividedByHundredBeforeFxRate() = runBlocking {
        // Dollar crosses: USDGBP=X 1 and USDEUR=X 1.15, so 1 GBP is 1.15 EUR.
        val answers = mapOf("VOD.L" to chart("GBp", "115.5"), "USDGBP=X" to chart("GBP", "1"), "USDEUR=X" to chart("EUR", "1.1500"))
        val result = fetchPriceCents(listOf("VOD.L"), "EUR", fake(answers, mutableListOf()))
        // 115.5 pence = 1.155 GBP; 1.155 * 1.15 = 1.32825 EUR
        assertEquals(mapOf("VOD.L" to 133L), result)
    }

    @Test
    fun pricesInDollarsEuroAndYenAreConvertedThroughTheDollar() = runBlocking {
        val calls = mutableListOf<String>()
        val answers = mapOf(
            "AAPL" to chart("USD", "100"),
            "VOD.L" to chart("GBp", "115.5"),
            "USDGBP=X" to chart("GBP", "0.75"),
            "USDEUR=X" to chart("EUR", "0.9"),
            "USDJPY=X" to chart("JPY", "150"),
        )
        // In dollars: 100 dollars, and 1.155 GBP at 1 / 0.75 dollars each.
        assertEquals(mapOf("AAPL" to 10_000L, "VOD.L" to 154L), fetchPriceCents(listOf("AAPL", "VOD.L"), "USD", fake(answers, calls)))
        assertEquals(1, calls.count { it.contains("USDGBP%3DX") })
        assertEquals(0, calls.count { it.contains("USDUSD") })

        // In euro: 100 dollars at 0.9; the euro quote of a stock needs no cross.
        assertEquals(mapOf("AAPL" to 9_000L), fetchPriceCents(listOf("AAPL"), "EUR", fake(answers, mutableListOf())))

        // In yen, hundredths: 100 dollars at 150 yen, and the same is 1 dollar of JPY 150 each.
        assertEquals(mapOf("AAPL" to 1_500_000L), fetchPriceCents(listOf("AAPL"), "JPY", fake(answers, mutableListOf())))
    }

    @Test
    fun aCurrencyWithoutAnswerGivesNullAndItsQuoteStillCounts() = runBlocking {
        val answers = mapOf("AAPL" to chart("USD", "100"), "NOTE.DE" to chart("EUR", "10"), "USDEUR=X" to notFound)
        val result = fetchPriceCents(listOf("AAPL", "NOTE.DE"), "EUR", fake(answers, mutableListOf()))
        assertEquals(mapOf<String, Long?>("AAPL" to null, "NOTE.DE" to 1_000L), result)
    }

    @Test
    fun unknownSymbolWithErrorShapeIsNull() = runBlocking {
        val result = fetchPriceCents(listOf("ZZZZNOTREAL"), "EUR", fake(mapOf("ZZZZNOTREAL" to notFound), mutableListOf()))
        assertEquals(mapOf<String, Long?>("ZZZZNOTREAL" to null), result)
    }

    @Test
    fun networkFailureIsNullAndNeverThrows() = runBlocking {
        val failing: suspend (String) -> String? = { throw java.io.IOException("offline") }
        assertEquals(mapOf<String, Long?>("AAPL" to null), fetchPriceCents(listOf("AAPL"), "EUR", failing))
        val nothing: suspend (String) -> String? = { null }
        assertEquals(mapOf<String, Long?>("AAPL" to null), fetchPriceCents(listOf("AAPL"), "EUR", nothing))
    }

    @Test
    fun fxRateIsFetchedOnceForTwoUsdSymbols() = runBlocking {
        val calls = mutableListOf<String>()
        val answers = mapOf(
            "AAPL" to chart("USD", "100"),
            "MSFT" to chart("USD", "50"),
            "USDEUR=X" to chart("EUR", "0.5"),
        )
        val result = fetchPriceCents(listOf("AAPL", "MSFT", "AAPL"), "EUR", fake(answers, calls))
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
        val result = fetchPriceCents(listOf("TINY.DE", "ZERO.DE"), "EUR", fake(answers, mutableListOf()))
        assertEquals(mapOf<String, Long?>("TINY.DE" to null, "ZERO.DE" to null), result)
    }

    @Test
    fun missingPriceIsNull() = runBlocking {
        val noPrice = """{"chart":{"result":[{"meta":{"currency":"EUR"}}],"error":null}}"""
        val result = fetchPriceCents(listOf("NOPRICE.DE"), "EUR", fake(mapOf("NOPRICE.DE" to noPrice), mutableListOf()))
        assertNull(result["NOPRICE.DE"])
    }

    /** Synthetic search response in the shape of the Yahoo search endpoint. */
    private fun search(vararg quotes: String) = """{"quotes":[${quotes.joinToString(",")}],"newsCount":0}"""

    private fun quote(symbol: String, type: String, long: String? = "Alpha Test Fund", short: String? = "Alpha Fund", exch: String = "Milan") =
        buildString {
            append("""{"symbol":"$symbol","quoteType":"$type","exchDisp":"$exch"""")
            long?.let { append(""","longname":"$it"""") }
            short?.let { append(""","shortname":"$it"""") }
            append("}")
        }

    @Test
    fun searchKeepsStocksEtfsAndFundsOnly() = runBlocking {
        val body = search(
            quote("AAA.MI", "ETF"),
            quote("TESTA", "EQUITY", long = "Test Corp", short = "Test"),
            quote("ALPHACOIN-USD", "CRYPTOCURRENCY"),
            quote("^TEST", "INDEX"),
            quote("TESTF", "MUTUALFUND", exch = "XETRA"),
            """{"exchDisp":"Milan","quoteType":"ETF"}""",
        )
        val result = searchSymbols("AAA", false, { body })
        assertEquals(
            listOf(
                SymbolMatch("AAA.MI", "Alpha Test Fund", "Milan", "ETF"),
                SymbolMatch("TESTA", "Test Corp", "Milan", "EQUITY"),
                SymbolMatch("TESTF", "Alpha Test Fund", "XETRA", "MUTUALFUND"),
            ),
            result,
        )
    }

    @Test
    fun searchForCoinsKeepsCryptocurrencyOnly() = runBlocking {
        val body = search(quote("TESTA", "EQUITY"), quote("ALPHACOIN-USD", "CRYPTOCURRENCY", exch = "CCC"))
        assertEquals(listOf(SymbolMatch("ALPHACOIN-USD", "Alpha Test Fund", "CCC", "CRYPTOCURRENCY")), searchSymbols("Alphacoin", true, { body }))
    }

    @Test
    fun nameFallsBackToShortnameThenEmpty() = runBlocking {
        val body = search(quote("AAA.MI", "ETF", long = null, short = "Short name"), quote("BBB.MI", "ETF", long = null, short = null))
        assertEquals(
            listOf(SymbolMatch("AAA.MI", "Short name", "Milan", "ETF"), SymbolMatch("BBB.MI", "", "Milan", "ETF")),
            searchSymbols("x", false, { body }),
        )
    }

    @Test
    fun noQuotesIsEmptyListAndNoHitsIsEmptyList() = runBlocking {
        assertEquals(emptyList<SymbolMatch>(), searchSymbols("nothing", false, { """{"quotes":[],"news":[]}""" }))
        assertEquals(emptyList<SymbolMatch>(), searchSymbols("nothing", false, { search(quote("TESTA", "INDEX")) }))
        assertEquals(emptyList<SymbolMatch>(), searchSymbols("   ", false, { error("no request for a blank query") }))
    }

    @Test
    fun badBodyOrFailedRequestIsNull() = runBlocking {
        assertNull(searchSymbols("AAA", false, { "not json" }))
        assertNull(searchSymbols("AAA", false, { """{"finance":{}}""" }))
        assertNull(searchSymbols("AAA", false, { null }))
    }

    @Test
    fun searchUrlEncodesTheQueryAndAsksForTenQuotes() = runBlocking {
        val urls = mutableListOf<String>()
        searchSymbols("Alpha & Co IE00B", false, { url -> urls += url; search() })
        assertEquals(
            listOf("https://query1.finance.yahoo.com/v1/finance/search?q=Alpha%20%26%20Co%20IE00B&quotesCount=10&newsCount=0"),
            urls,
        )
    }

    @Test
    fun searchKeepsAtMostTenHits() = runBlocking {
        val body = search(*Array(12) { quote("T$it", "EQUITY") })
        assertEquals(10, searchSymbols("T", false, { body })?.size)
    }

    @Test
    fun quotePageUrlPercentEncodesTheSymbol() {
        assertEquals("https://finance.yahoo.com/quote/AAPL/", quotePageUrl("AAPL"))
        assertEquals("https://finance.yahoo.com/quote/ENI.MI/", quotePageUrl("ENI.MI"))
        assertEquals("https://finance.yahoo.com/quote/%5EGSPC/", quotePageUrl("^GSPC"))
        assertEquals("https://finance.yahoo.com/quote/USDEUR%3DX/", quotePageUrl("USDEUR=X"))
        assertEquals("https://finance.yahoo.com/quote/BTC-EUR/", quotePageUrl("BTC-EUR"))
    }
}
