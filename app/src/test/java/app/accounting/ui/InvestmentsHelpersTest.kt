package app.accounting.ui

import app.accounting.model.Holding
import app.accounting.model.portfolioTotals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

/** Synthetic holdings only. */
class InvestmentsHelpersTest {

    private fun holding(
        ticker: String,
        quantity: Double,
        cost: Long,
        realized: Long = 0L,
        price: Long? = null,
    ): Holding {
        val market = price?.let { Math.round(quantity * it) }
        return Holding(
            ticker = ticker,
            quantity = quantity,
            costCents = cost,
            realizedGainCents = realized,
            priceCents = price,
            marketValueCents = market,
            unrealizedGainCents = market?.minus(cost),
        )
    }

    @Test
    fun gainPercentIsGainOverCost() {
        assertEquals(20.0, gainPercent(2_000L, 10_000L)!!, 1e-9)
        assertEquals(-25.0, gainPercent(-2_500L, 10_000L)!!, 1e-9)
        assertNull(gainPercent(100L, 0L))
    }

    @Test
    fun perSharePriceRoundsHalfUp() {
        assertEquals(1_000L, perSharePriceCents(10_000L, 10.0))
        assertEquals(333L, perSharePriceCents(1_000L, 3.0))
        assertEquals(667L, perSharePriceCents(2_000L, 3.0))
        assertEquals(1_250L, perSharePriceCents(5_000L, 4.0))
        // 5 over 2 is 2.5 cents: HALF_UP gives 3, not 2.
        assertEquals(3L, perSharePriceCents(5L, 2.0))
        assertNull(perSharePriceCents(1_000L, 0.0))
    }

    @Test
    fun parseQuantityAcceptsBothSeparatorsAndRefusesNonPositive() {
        assertEquals(10.0, parseQuantity("10")!!, 1e-9)
        assertEquals(2.5, parseQuantity("2,5")!!, 1e-9)
        assertEquals(2.5, parseQuantity(" 2.5 ")!!, 1e-9)
        assertNull(parseQuantity(""))
        assertNull(parseQuantity("0"))
        assertNull(parseQuantity("-1"))
        assertNull(parseQuantity("abc"))
    }

    @Test
    fun formatting() {
        assertEquals("10", formatQuantity(10.0, Locale.US))
        assertEquals("2.5", formatQuantity(2.5, Locale.US))
        assertEquals("+12.5%", formatPercent(12.5, Locale.US))
        assertEquals("−4.0%", formatPercent(-4.0, Locale.US))
    }

    @Test
    fun summaryWithNoPricesShowsCost() {
        val s = portfolioSummary(listOf(holding("AAA", 10.0, 10_000L)))
        assertEquals(HeroKind.INVESTED, s.heroKind)
        assertEquals(10_000L, s.heroCents)
        assertEquals(10_000L, s.openCostCents)
        assertNull(s.unrealizedCents)
    }

    @Test
    fun summaryWithSomePricesCountsUnpricedAtCost() {
        val s = portfolioSummary(
            listOf(
                holding("AAA", 10.0, 10_000L, price = 1_200L),
                holding("BBB", 5.0, 4_000L),
            ),
        )
        assertEquals(HeroKind.MARKET_VALUE_PARTIAL, s.heroKind)
        assertEquals(16_000L, s.heroCents)
        assertEquals(14_000L, s.openCostCents)
        assertEquals(10_000L, s.pricedCostCents)
        assertEquals(2_000L, s.unrealizedCents)
    }

    @Test
    fun summaryWithAllPricedAndClosedPosition() {
        val s = portfolioSummary(
            listOf(
                holding("AAA", 6.0, 6_000L, realized = 1_000L, price = 1_500L),
                holding("CCC", 0.0, 0L, realized = -300L),
            ),
        )
        assertEquals(HeroKind.MARKET_VALUE, s.heroKind)
        assertEquals(9_000L, s.heroCents)
        assertEquals(3_000L, s.unrealizedCents)
        assertEquals(700L, s.realizedCents)
    }

    @Test
    fun heroMatchesHomeFigureForMixedHoldings() {
        val holdings = listOf(
            holding("AAA", 10.0, 10_000L, price = 1_200L),
            holding("BBB", 5.0, 4_000L),
            holding("CCC", 0.0, 0L, realized = 500L),
        )
        val s = portfolioSummary(holdings)
        assertEquals(12_000L + 4_000L, s.heroCents)
        assertEquals(investmentsValue(portfolioTotals(holdings)), formatCents(s.heroCents))
    }

    @Test
    fun tradeTotalIsQuantityTimesPriceRoundedHalfUp() {
        assertEquals(9_999L, tradeTotalCents("3", "33,33"))
        assertEquals(9_999L, tradeTotalCents("3", "33.33"))
        assertEquals(10_000L, tradeTotalCents("4", "25"))
        // 2,5 × 0,01 = 0,025 → 0,03 (half up)
        assertEquals(3L, tradeTotalCents("2,5", "0.01"))
        assertEquals(2L, tradeTotalCents("2", "0.01"))
        assertEquals(1_234_56L, tradeTotalCents("0.5", "2469,12"))
    }

    @Test
    fun tradeTotalReadsUpToEightDecimals() {
        // 2 × 12,345 = 24,69 (the price is 12.345, not 12,345)
        assertEquals(2_469L, tradeTotalCents("2", "12.345"))
        // 100 × 0,12345678 = 12,345678 → 1235 cents
        assertEquals(1_235L, tradeTotalCents("100", "0,12345678"))
        // 0,00012345 × 30000 = 3,7035 → 370 cents
        assertEquals(370L, tradeTotalCents("0,00012345", "30000"))
    }

    @Test
    fun tradeTotalRejectsInvalidOrNonPositive() {
        assertNull(tradeTotalCents("", "10"))
        assertNull(tradeTotalCents("3", ""))
        assertNull(tradeTotalCents("abc", "10"))
        assertNull(tradeTotalCents("0", "10"))
        assertNull(tradeTotalCents("3", "0"))
        assertNull(tradeTotalCents("3", "-1"))
        // 0,000001 × 0,01 rounds to zero cents
        assertNull(tradeTotalCents("0.000001", "0.01"))
    }

    @Test
    fun emptyPortfolioShowsZeroInvested() {
        val s = portfolioSummary(emptyList())
        assertEquals(HeroKind.INVESTED, s.heroKind)
        assertEquals(0L, s.heroCents)
        assertNull(s.unrealizedCents)
    }
}
