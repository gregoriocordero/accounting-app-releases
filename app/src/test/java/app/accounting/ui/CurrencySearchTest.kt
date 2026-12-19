package app.accounting.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Activity search by amount finds a row by its own amount and by its main-currency value. Plain JVM, synthetic amounts. */
class CurrencySearchTest {

    // A row of 50 dollars that is 46 euro.
    private val dollarRow = SearchFields(
        description = "Hotel", category = null, where = null, peer = null, amountCents = 4600, nativeCents = 5000,
    )

    @Test
    fun theAmountInTheRowsOwnCurrencyFindsIt() {
        assertTrue(matchesSearch("50", dollarRow))
        assertTrue(matchesSearch("50.00", dollarRow))
    }

    @Test
    fun theMainCurrencyValueFindsItToo() {
        assertTrue(matchesSearch("46", dollarRow))
        assertTrue(matchesSearch("46,00", dollarRow))
    }

    @Test
    fun anotherAmountDoesNotFindIt() {
        assertFalse(matchesSearch("51", dollarRow))
    }
}
