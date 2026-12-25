package app.accounting.ui

import app.accounting.data.PotPart
import app.accounting.model.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The donut of a whole account with pots (synthetic values only). Plain JVM: the maths of [potRows], [accountPots] and [mainValueOf]. */
class AccountPotsTest {

    private val store = Store.BANK
    private val colors = LightTokens.donutSeries
    private val freeColor = LightTokens.donutOther
    private val names = mapOf(1L to "Emergency", 2L to "Holiday", 3L to "Car", 4L to "Rent", 5L to "Gifts", 6L to "Books", 7L to "Tax")

    private fun rows(pots: List<Pair<Long, Long>>, free: Long = 0L) =
        potRows(pots, names, free, "Other pots", "Free", colors, freeColor)

    @Test
    fun potsSortedByAmountWithFreeLast() {
        val result = rows(listOf(1L to 300L, 2L to 900L, 3L to 500L), free = 200L)
        assertEquals(listOf("Holiday", "Car", "Emergency", "Free"), result.map { it.label })
        assertEquals(listOf(900L, 500L, 300L, 200L), result.map { it.cents })
        assertEquals(listOf(colors[0], colors[1], colors[2], freeColor), result.map { it.color })
        assertTrue(result.last().free)
        assertEquals(listOf(2L, 3L, 1L, null), result.map { it.potId })
    }

    @Test
    fun zeroAndNegativeValuesAreLeftOut() {
        val result = rows(listOf(1L to 0L, 2L to -40L, 3L to 100L), free = 0L)
        assertEquals(listOf("Car"), result.map { it.label })
    }

    @Test
    fun fivePotsAreAllNamedWithoutOtherPots() {
        val result = rows((1L..5L).map { it to it * 100L })
        assertEquals(5, result.size)
        assertTrue(result.none { it.potId == null })
        assertEquals(listOf(5L, 4L, 3L, 2L, 1L), result.map { it.potId })
    }

    @Test
    fun sixPotsFoldTheSmallestOneIntoOtherPotsAsFifth() {
        // Largest four stay; the other two (200 and 100) form "Other pots" in the fifth colour.
        val result = rows((1L..6L).map { it to it * 100L })
        assertEquals(listOf(6L, 5L, 4L, 3L), result.take(4).map { it.potId })
        val other = result[4]
        assertNull(other.potId)
        assertEquals("Other pots", other.label)
        assertEquals(300L, other.cents)
        assertEquals(colors[4], other.color)
        assertEquals(5, result.size)
    }

    @Test
    fun freeIsOmittedWhenZero() {
        assertTrue(rows(listOf(1L to 100L), free = 0L).none { it.free })
    }

    @Test
    fun otherPotsAndFreeNeverShareAColour() {
        assertEquals(5, colors.size)
        assertEquals(5, DarkTokens.donutSeries.size)
        assertFalse(colors.contains(freeColor))
        assertNotEquals(colors[4], freeColor)
        assertNotEquals(DarkTokens.donutSeries[4], DarkTokens.donutOther)
    }

    @Test
    fun mainValueOfConvertsAtTheRateAndKeepsZeroAndTheMainCurrency() {
        val latest = mapOf("USD" to 0.5)
        assertEquals(1_234L, mainValueOf(1_234L, "EUR", "EUR", latest))
        assertEquals(0L, mainValueOf(0L, "GBP", "EUR", latest))
        assertEquals(50_000L, mainValueOf(100_000L, "USD", "EUR", latest))
        assertNull(mainValueOf(100_000L, "GBP", "EUR", latest))
    }

    @Test
    fun oneForeignCurrencyUsesItsOwnAmounts() {
        val parts = listOf(PotPart(1L, store, "USD", 30_000L), PotPart(2L, store, "USD", 20_000L))
        val pots = accountPots(store, listOf("USD"), mapOf("USD" to 100_000L), parts, names, "EUR", emptyMap(), "Other pots", "Free", colors, freeColor)!!
        assertEquals("USD", pots.currency)
        assertEquals(100_000L, pots.centreCents)
        assertEquals(listOf("Emergency", "Holiday", "Free"), pots.rows.map { it.label })
        assertEquals(listOf(30_000L, 20_000L, 50_000L), pots.rows.map { it.cents })
        assertTrue(pots.uncovered.isEmpty())
    }

    @Test
    fun notCoveredMoneyIsNamedAndFreeIsZero() {
        val parts = listOf(PotPart(1L, store, "EUR", 80_000L))
        val pots = accountPots(store, listOf("EUR"), mapOf("EUR" to 50_000L), parts, names, "EUR", emptyMap(), "Other pots", "Free", colors, freeColor)!!
        assertEquals(50_000L, pots.centreCents)
        assertEquals(listOf("Emergency"), pots.rows.map { it.label })
        assertEquals(listOf("EUR" to 30_000L), pots.uncovered)
    }

    @Test
    fun severalCurrenciesConvertAndLeaveOutAWithoutARate() {
        val latest = mapOf("USD" to 0.5)
        val parts = listOf(
            PotPart(1L, store, "EUR", 30_000L),
            PotPart(2L, store, "USD", 100_000L),
            PotPart(3L, store, "GBP", 10_000L),
        )
        val balances = mapOf("EUR" to 100_000L, "USD" to 200_000L, "GBP" to 50_000L)
        val pots = accountPots(store, listOf("EUR", "USD", "GBP"), balances, parts, names, "EUR", latest, "Other pots", "Free", colors, freeColor)!!
        assertEquals("EUR", pots.currency)
        // Centre: EUR 100 000 + USD 200 000 at 0.5; GBP has no rate, so it adds nothing.
        assertEquals(200_000L, pots.centreCents)
        // Holiday 100 000 USD = 50 000 (largest); Emergency 30 000; Car has no rate and is left out;
        // Free = (100 000 - 30 000) EUR + (200 000 - 100 000) USD at 0.5 = 120 000.
        assertEquals(listOf("Holiday", "Emergency", "Free"), pots.rows.map { it.label })
        assertEquals(listOf(50_000L, 30_000L, 120_000L), pots.rows.map { it.cents })
        assertTrue(pots.uncovered.isEmpty())
    }

    @Test
    fun noPartsMeansNoDonut() {
        assertNull(accountPots(store, listOf("EUR"), mapOf("EUR" to 1_000L), emptyList(), names, "EUR", emptyMap(), "Other pots", "Free", colors, freeColor))
        val otherStore = listOf(PotPart(1L, Store.CASH, "EUR", 500L))
        assertNull(accountPots(store, listOf("EUR"), mapOf("EUR" to 1_000L), otherStore, names, "EUR", emptyMap(), "Other pots", "Free", colors, freeColor))
    }
}
