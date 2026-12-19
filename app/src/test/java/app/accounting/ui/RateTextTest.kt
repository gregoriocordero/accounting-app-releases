package app.accounting.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

/**
 * The rate line: four significant digits for small rates, two decimals at least, the integer part never rounded, and
 * the main currency as the locale writes money (symbol before the amount in English, after it in Italian).
 */
class RateTextTest {

    @Test
    fun englishShowsTheRateWithTheSymbolBeforeIt() {
        assertEquals("€0.9371", rateText(BigDecimal("0.9371"), "EUR", Locale.US))
        assertEquals("€0.9000", rateText(BigDecimal("0.9"), "EUR", Locale.US))
        assertEquals("€0.000009371", rateText(BigDecimal("0.0000093712"), "EUR", Locale.US))
        assertEquals("€155.23", rateText(BigDecimal("155.234"), "EUR", Locale.US))
        assertEquals("€30,124.50", rateText(BigDecimal("30124.5"), "EUR", Locale.US))
    }

    @Test
    fun italianShowsTheRateWithTheSymbolAfterIt() {
        val nbsp = "\u00A0"
        assertEquals("0,9371${nbsp}€", rateText(BigDecimal("0.9371"), "EUR", Locale.ITALY))
        assertEquals("0,9000${nbsp}€", rateText(BigDecimal("0.9"), "EUR", Locale.ITALY))
        assertEquals("0,000009371${nbsp}€", rateText(BigDecimal("0.0000093712"), "EUR", Locale.ITALY))
        assertEquals("155,23${nbsp}€", rateText(BigDecimal("155.234"), "EUR", Locale.ITALY))
        assertEquals("30.124,50${nbsp}€", rateText(BigDecimal("30124.5"), "EUR", Locale.ITALY))
    }

    @Test
    fun aCurrencyWithoutASymbolOfItsOwnShowsItsCode() {
        // Swiss francs: the code stands in for the symbol, with no space, as formatCents writes it.
        assertEquals("CHF0.9371", rateText(BigDecimal("0.9371"), "CHF", Locale.US))
    }
}
