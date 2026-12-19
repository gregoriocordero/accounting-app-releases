package app.accounting.market

import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Synthetic chart responses in the shape of the Yahoo chart endpoint, bars in Europe/London (winter: UTC). */
@RunWith(RobolectricTestRunner::class)
class LiveBarTest {

    private val from: LocalDate = LocalDate.of(2026, 6, 1)

    /** 2026-12-18 (Friday) 00:00 London. */
    private val friday = 1797552000L

    /** 2026-12-19 (Saturday) 15:00 London: a live price, not a close. */
    private val saturdayAt15 = 1797692400L

    private fun chart(stamps: List<Long>, closes: List<String>, liveTime: Long): String =
        """{"chart":{"result":[{"meta":{"currency":"EUR","exchangeTimezoneName":"Europe/London",""" +
            """"regularMarketPrice":0.9301,"regularMarketTime":$liveTime},"timestamp":[${stamps.joinToString()}],""" +
            """"indicators":{"quote":[{"close":[${closes.joinToString()}]}]}}],"error":null}}"""

    private fun ratesOn(body: String, today: LocalDate): List<DayRate>? = runBlocking {
        fetchUsdRates("EUR", from, today, { body })
    }

    @Test
    fun liveBarOfTodayIsTodaysRate() {
        val body = chart(stamps = listOf(saturdayAt15), closes = listOf("0.9301"), liveTime = saturdayAt15)
        assertEquals(listOf(DayRate(LocalDate.of(2026, 12, 19), 0.9301)), ratesOn(body, LocalDate.of(2026, 12, 19)))
    }

    @Test
    fun liveBarOfAnotherDayIsSkippedSoTheWeekendIsNotACloseOfSaturday() {
        val body = chart(stamps = listOf(friday, saturdayAt15), closes = listOf("0.93", "0.9301"), liveTime = saturdayAt15)
        assertEquals(listOf(DayRate(LocalDate.of(2026, 12, 18), 0.93)), ratesOn(body, LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun midnightBarWhoseStampIsTheMarketTimeIsAClose() {
        val body = chart(stamps = listOf(friday), closes = listOf("0.93"), liveTime = friday)
        assertEquals(listOf(DayRate(LocalDate.of(2026, 12, 18), 0.93)), ratesOn(body, LocalDate.of(2026, 12, 20)))
    }
}
