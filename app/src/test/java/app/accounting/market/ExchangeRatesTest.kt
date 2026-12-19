package app.accounting.market

import java.io.IOException
import java.time.LocalDate
import java.util.Currency
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Synthetic chart responses in the shape of the Yahoo chart endpoint, bars in Europe/London. */
@RunWith(RobolectricTestRunner::class)
class ExchangeRatesTest {

    private val from: LocalDate = LocalDate.of(2026, 6, 1)
    private val today: LocalDate = LocalDate.of(2026, 12, 18)

    /** Epoch seconds, London time: 2026-07-01 00:00 (summer, 23:00 UTC the day before), 2026-12-01 00:00 (winter), 2026-12-18 00:00. */
    private val summerMidnight = 1782860400L
    private val winterMidnight = 1796083200L
    private val todayMidnight = 1797552000L
    private val todayAt15 = 1797606000L

    private fun chart(
        currency: String = "EUR",
        stamps: List<Long> = emptyList(),
        closes: List<String> = emptyList(),
        live: String? = null,
        liveTime: Long? = null,
    ): String {
        val meta = listOfNotNull(
            "\"currency\":\"$currency\"",
            "\"exchangeTimezoneName\":\"Europe/London\"",
            live?.let { "\"regularMarketPrice\":$it" },
            liveTime?.let { "\"regularMarketTime\":$it" },
        ).joinToString(",")
        return """{"chart":{"result":[{"meta":{$meta},"timestamp":[${stamps.joinToString()}],""" +
            """"indicators":{"quote":[{"close":[${closes.joinToString()}]}]}}],"error":null}}"""
    }

    private fun rates(body: String?, currency: String = "EUR") = runBlocking {
        fetchUsdRates(currency, from, today, { body })
    }

    @Test
    fun summerAndWinterBarsAreTheirLondonDay() {
        val body = chart(stamps = listOf(summerMidnight, winterMidnight), closes = listOf("0.92", "0.93"))
        assertEquals(
            listOf(DayRate(LocalDate.of(2026, 7, 1), 0.92), DayRate(LocalDate.of(2026, 12, 1), 0.93)),
            rates(body),
        )
    }

    @Test
    fun nullAndNotPositiveClosesAreSkipped() {
        val body = chart(stamps = listOf(winterMidnight, winterMidnight + 86_400, winterMidnight + 172_800), closes = listOf("null", "0.5", "-1"))
        assertEquals(listOf(DayRate(LocalDate.of(2026, 12, 2), 0.5)), rates(body))
    }

    @Test
    fun todaysLivePriceIsAddedWhenThereIsNoBarOfToday() {
        val body = chart(stamps = listOf(winterMidnight), closes = listOf("0.93"), live = "0.9301", liveTime = todayAt15)
        assertEquals(
            listOf(DayRate(LocalDate.of(2026, 12, 1), 0.93), DayRate(today, 0.9301)),
            rates(body),
        )
    }

    @Test
    fun barOfTodayBeatsTheLivePrice() {
        val body = chart(stamps = listOf(todayMidnight), closes = listOf("0.94"), live = "0.9301", liveTime = todayAt15)
        assertEquals(listOf(DayRate(today, 0.94)), rates(body))
    }

    @Test
    fun livePriceFromAnotherDayIsIgnored() {
        val body = chart(live = "0.9301", liveTime = winterMidnight)
        assertEquals(emptyList<DayRate>(), rates(body))
    }

    @Test
    fun laterBarOfTheSameDayWins() {
        val body = chart(stamps = listOf(winterMidnight, winterMidnight + 3600), closes = listOf("0.93", "0.94"))
        assertEquals(listOf(DayRate(LocalDate.of(2026, 12, 1), 0.94)), rates(body))
    }

    @Test
    fun otherCurrencyInTheAnswerIsNull() {
        val body = chart(currency = "GBP", stamps = listOf(winterMidnight), closes = listOf("0.86"))
        assertNull(rates(body, currency = "EUR"))
    }

    @Test
    fun errorBodyOrNotAChartIsNull() {
        assertNull(rates("""{"chart":{"result":null,"error":{"code":"Not Found","description":"No data found"}}}"""))
        assertNull(rates("""{"finance":{}}"""))
        assertNull(rates("not json"))
    }

    @Test
    fun failedRequestIsNullAndNeverThrows() = runBlocking {
        assertNull(fetchUsdRates("EUR", from, today, { null }))
        assertNull(fetchUsdRates("EUR", from, today, { throw IOException("offline") }))
    }

    @Test
    fun chartWithoutUsableCloseIsEmptyList() {
        assertEquals(emptyList<DayRate>(), rates(chart(currency = "EUR", stamps = listOf(winterMidnight), closes = listOf("null"))))
    }

    @Test
    fun usdNeedsNoRequest() = runBlocking {
        assertEquals(emptyList<DayRate>(), fetchUsdRates("USD", from, today, { error("no request for USD") }))
    }

    @Test
    fun requestUrlAsksForTheDaysInclusiveOfToday() = runBlocking {
        val urls = mutableListOf<String>()
        fetchUsdRates("EUR", LocalDate.of(2026, 12, 1), today, { url -> urls += url; null })
        assertEquals(
            listOf(
                "https://query1.finance.yahoo.com/v8/finance/chart/USDEUR%3DX?interval=1d&period1=1796083200&period2=1797638400",
            ),
            urls,
        )
    }

    @Test
    fun everyOfferedCurrencyIsKnownWithAtMostTwoDecimals() {
        assertEquals(CURRENCY_CODES.size, CURRENCY_CODES.distinct().size)
        for (code in CURRENCY_CODES) {
            val digits = Currency.getInstance(code).defaultFractionDigits
            assertTrue("$code has $digits decimals", digits in 0..2)
        }
    }
}
