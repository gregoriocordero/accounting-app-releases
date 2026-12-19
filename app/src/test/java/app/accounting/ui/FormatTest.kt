package app.accounting.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class FormatTest {
    private fun String.plainSpaces() = replace(' ', ' ').replace(' ', ' ')

    @Test
    fun formatCentsItaly() {
        assertEquals("1.234,56 €", formatCents(123456, Locale.ITALY).plainSpaces())
    }

    @Test
    fun formatCentsUs() {
        assertEquals("€1,234.56", formatCents(123456, Locale.US).plainSpaces())
    }

    @Test
    fun parseAcceptsSupportedFormats() {
        assertEquals(1200L, parseAmountToCents("12"))
        assertEquals(1250L, parseAmountToCents("12,5"))
        assertEquals(1250L, parseAmountToCents("12.50"))
        assertEquals(123456L, parseAmountToCents("1.234,56"))
        assertEquals(123456L, parseAmountToCents("1,234.56"))
        assertEquals(720L, parseAmountToCents("€ 7,20"))
        assertEquals(1200L, parseAmountToCents("  12  "))
        assertEquals(5L, parseAmountToCents("0,05"))
        assertEquals(123400L, parseAmountToCents("1.234"))
        assertEquals(1234567890L, parseAmountToCents("12.345.678,9"))
    }

    @Test
    fun parseRejectsInvalidInput() {
        assertNull(parseAmountToCents(""))
        assertNull(parseAmountToCents("   "))
        assertNull(parseAmountToCents("abc"))
        assertNull(parseAmountToCents("12a"))
        assertNull(parseAmountToCents("1 234,56"))
        assertNull(parseAmountToCents("1.2345"))
        assertNull(parseAmountToCents("1,2345"))
        assertNull(parseAmountToCents("12.5.3"))
        assertNull(parseAmountToCents("12,"))
        assertNull(parseAmountToCents(",5"))
        assertNull(parseAmountToCents("0"))
        assertNull(parseAmountToCents("0,00"))
        assertNull(parseAmountToCents("-5"))
        assertNull(parseAmountToCents("€"))
    }

    @Test
    fun formatCentsOtherCurrencies() {
        assertEquals("$1,234.56", formatCents(123456, Locale.US, "USD").plainSpaces())
        assertEquals("£1,234.56", formatCents(123456, Locale.UK, "GBP").plainSpaces())
        assertEquals("1.234,56 USD", formatCents(123456, Locale.ITALY, "USD").plainSpaces())
        assertEquals("¥1,235", formatCents(123456, Locale.US, "JPY").plainSpaces())
        assertEquals("1.235 JPY", formatCents(123456, Locale.ITALY, "JPY").plainSpaces())
        assertEquals("CA$1,234.56", formatCents(123456, Locale.US, "CAD").plainSpaces())
    }

    @Test
    fun formatCentsNegativeAndHalfUpWithoutDecimals() {
        assertEquals("−$1,234.56", formatCents(-123456, Locale.US, "USD").plainSpaces())
        assertEquals("−¥2", formatCents(-150, Locale.US, "JPY").plainSpaces())
        assertEquals("¥2", formatCents(150, Locale.US, "JPY").plainSpaces())
    }

    @Test
    fun formatCentsDefaultsToTheMainCurrency() {
        assertEquals("€1,234.56", formatCents(123456, Locale.US).plainSpaces())
        try {
            mainCurrencyCode = "USD"
            assertEquals("$1,234.56", formatCents(123456, Locale.US).plainSpaces())
        } finally {
            mainCurrencyCode = "EUR"
        }
        assertEquals("€1,234.56", formatCents(123456, Locale.US).plainSpaces())
    }

    @Test
    fun currencyNameStartsWithCapital() {
        assertEquals("US Dollar", currencyName("USD", Locale.US))
        assertEquals("Dollaro statunitense", currencyName("USD", Locale.ITALY))
    }

    @Test
    fun parseAcceptsCurrencyMarks() {
        assertEquals(1250L, parseAmountToCents("US$ 12,50"))
        assertEquals(1250L, parseAmountToCents("12.50 USD"))
        assertEquals(1250L, parseAmountToCents("12,50 usd"))
        assertEquals(300L, parseAmountToCents("CA$3"))
        assertEquals(120000L, parseAmountToCents("¥ 1.200"))
        assertNull(parseAmountToCents("1 234,56 USD"))
        assertNull(parseAmountToCents("USD"))
    }

    @Test
    fun parseSignedCentsAcceptsCurrencyMarks() {
        assertEquals(-1200L, parseSignedCents("-12 USD"))
        assertEquals(1200L, parseSignedCents("€ 12"))
    }

    private fun dec(text: String) = parseDecimalInput(text)?.toPlainString()

    @Test
    fun parseDecimalInputSingleSeparatorIsDecimal() {
        assertEquals("12.345", dec("12.345"))
        assertEquals("12.345", dec("12,345"))
        assertEquals("0.00012345", dec("0,00012345"))
        assertEquals("0.12345678", dec("0,12345678"))
        assertEquals("1234.5", dec("1 234,5"))
        assertEquals("1234.5", dec("1 234,5"))
        assertEquals("1234.5", dec("€ 1 234,5"))
        assertEquals("250", dec("250"))
    }

    @Test
    fun parseDecimalInputBothSeparatorsLastIsDecimal() {
        assertEquals("1234.5678", dec("1.234,5678"))
        assertEquals("1234.56", dec("1,234.56"))
        assertEquals("1234567.89", dec("1.234.567,89"))
    }

    @Test
    fun parseDecimalInputRepeatedSeparatorIsThousands() {
        assertEquals("1234567", dec("1.234.567"))
        assertEquals("1234567", dec("1,234,567"))
    }

    @Test
    fun parseDecimalInputRefusesInvalid() {
        assertNull(dec(",5"))
        assertNull(dec("5,"))
        assertNull(dec("1.2.3"))
        assertNull(dec("1.234,5.6"))
        assertNull(dec("1.2345.678"))
        assertNull(dec("abc"))
        assertNull(dec(""))
        assertNull(dec("."))
        assertNull(dec("-5"))
        assertNull(dec("0"))
        assertNull(dec("0,00"))
        assertNull(dec("1,2.345"))
    }

    @Test
    fun parseDecimalInputLimitsDecimals() {
        assertEquals("1.23456789", dec("1,23456789"))
        assertNull(parseDecimalInput("1,234567891", 8))
        assertEquals("1.2345", parseDecimalInput("1,2345", 4)?.toPlainString())
        assertNull(parseDecimalInput("1,23456", 4))
    }

    @Test
    fun decimalToCentsRoundsHalfUp() {
        assertEquals(2469L, parseDecimalInput("24.69")?.let { decimalToCents(it) })
        assertEquals(1235L, decimalToCents(java.math.BigDecimal("12.345678")))
        assertEquals(370L, decimalToCents(java.math.BigDecimal("3.7035")))
        assertEquals(20_000L, parseDecimalInput("199,995")?.let { decimalToCents(it) })
        assertNull(decimalToCents(java.math.BigDecimal("0.004")))
    }
}
