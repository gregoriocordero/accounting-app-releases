package app.accounting.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth
import java.util.Locale

/** Short month labels use the phone language and start with a capital. */
class MonthShortLabelTest {
    @Test
    fun englishShortMonthIsCapitalised() {
        assertEquals("Dec 2026", monthShortLabel(YearMonth.of(2026, 12), Locale.US))
        assertEquals("Nov 2026", monthShortLabel(YearMonth.of(2026, 11), Locale.US))
    }

    @Test
    fun italianShortMonthIsCapitalised() {
        assertEquals("Dic 2026", monthShortLabel(YearMonth.of(2026, 12), Locale.ITALY))
        assertEquals("Mag 2026", monthShortLabel(YearMonth.of(2026, 5), Locale.ITALY))
    }
}
