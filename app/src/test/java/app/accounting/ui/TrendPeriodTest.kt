package app.accounting.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TrendPeriodTest {

    @Test
    fun monthRangeCoversTheMonth() {
        val range = trendPeriodRange(yearly = false, year = 2024, period = 2)
        assertEquals(LocalDate.of(2024, 2, 1), range.start)
        assertEquals(LocalDate.of(2024, 2, 29), range.endInclusive)
    }

    @Test
    fun yearRangeCoversTheYear() {
        val range = trendPeriodRange(yearly = true, year = 2026, period = 2025)
        assertEquals(LocalDate.of(2025, 1, 1), range.start)
        assertEquals(LocalDate.of(2025, 12, 31), range.endInclusive)
    }
}
