package app.accounting.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TrendLineEndTest {

    private val today = LocalDate.of(2026, 3, 15)

    @Test
    fun monthlyCurrentYearStopsAtCurrentMonth() {
        assertEquals(2, lineEndIndex(yearly = false, year = 2026, today = today))
    }

    @Test
    fun monthlyPastYearShowsAllMonths() {
        assertEquals(Int.MAX_VALUE, lineEndIndex(yearly = false, year = 2025, today = today))
    }

    @Test
    fun yearlyShowsAllYears() {
        assertEquals(Int.MAX_VALUE, lineEndIndex(yearly = true, year = 2026, today = today))
    }
}
