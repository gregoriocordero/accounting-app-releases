package app.accounting.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

class ScreenLogicTest {

    @Test
    fun monthRangeCoversWholeMonthIncludingLeapFebruary() {
        val range = spendingRange(yearly = false, month = YearMonth.of(2028, 2), year = 2028)
        assertEquals(LocalDate.of(2028, 2, 1), range.start)
        assertEquals(LocalDate.of(2028, 2, 29), range.endInclusive)
    }

    @Test
    fun yearRangeIgnoresTheSelectedMonth() {
        val range = spendingRange(yearly = true, month = YearMonth.of(2025, 3), year = 2025)
        assertEquals(LocalDate.of(2025, 1, 1), range.start)
        assertEquals(LocalDate.of(2025, 12, 31), range.endInclusive)
    }

    @Test
    fun monthlyGroupLabelIsNarrowMonthName() {
        val labels = (1..12).map { trendGroupLabel(it, yearly = false, locale = Locale.US) }
        assertEquals(listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D"), labels)
    }

    @Test
    fun yearlyGroupLabelIsTheYear() {
        assertEquals("2025", trendGroupLabel(2025, yearly = true, locale = Locale.US))
    }

    @Test
    fun allZeroValuesAreNoData() {
        assertFalse(hasAnyValue(listOf(0L, 0L)))
        assertFalse(hasAnyValue(emptyList()))
        assertTrue(hasAnyValue(listOf(0L, -1L)))
    }
}
