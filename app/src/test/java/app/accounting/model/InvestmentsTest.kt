package app.accounting.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class InvestmentsTest {

    private fun buy(day: Int, ticker: String, qty: Double, cents: Long) =
        Trade(LocalDate.of(2026, 1, day), ticker, TradeSide.BUY, qty, cents, "")

    private fun sell(day: Int, ticker: String, qty: Double, cents: Long) =
        Trade(LocalDate.of(2026, 1, day), ticker, TradeSide.SELL, qty, cents, "")

    @Test
    fun `buy buy partial sell uses average cost`() {
        val trades = listOf(
            buy(1, "AAA", 10.0, 100_000),
            buy(2, "AAA", 10.0, 200_000),
            sell(3, "AAA", 5.0, 100_000),
        )
        val h = computeHoldings(trades, emptyMap()).single()
        // Average 15000 per unit; 5 sold removes 75000 of 300000 cost.
        assertEquals(15.0, h.quantity, 1e-9)
        assertEquals(225_000L, h.costCents)
        assertEquals(25_000L, h.realizedGainCents)
        assertNull(h.priceCents)
    }

    @Test
    fun `full sell closes the position and keeps realized gain`() {
        val trades = listOf(buy(1, "AAA", 4.0, 40_000), sell(2, "AAA", 4.0, 50_000))
        val h = computeHoldings(trades, emptyMap()).single()
        assertEquals(0.0, h.quantity, 0.0)
        assertEquals(0L, h.costCents)
        assertEquals(10_000L, h.realizedGainCents)
    }

    @Test
    fun `same-day buy and sell count in order of entry whatever the input order`() {
        // The database lists newest first; the buy was entered before the sell on the same day.
        val trades = listOf(sell(1, "AAA", 10.0, 15_000).copy(id = 2), buy(1, "AAA", 10.0, 10_000).copy(id = 1))
        val h = computeHoldings(trades, emptyMap()).single()
        assertEquals(0.0, h.quantity, 1e-9)
        assertEquals(5_000L, h.realizedGainCents)
        assertEquals(5_000L, saleGains(trades).single().gainCents)
    }

    @Test
    fun `price gives market value and unrealized gain`() {
        val trades = listOf(buy(1, "AAA", 15.0, 225_000))
        val h = computeHoldings(trades, mapOf("AAA" to 20_000L)).single()
        assertEquals(20_000L, h.priceCents)
        assertEquals(300_000L, h.marketValueCents)
        assertEquals(75_000L, h.unrealizedGainCents)
    }

    @Test
    fun `market value rounds half up to cents`() {
        val h = computeHoldings(listOf(buy(1, "AAA", 0.5, 50)), mapOf("AAA" to 201L)).single()
        assertEquals(101L, h.marketValueCents)
        assertEquals(51L, h.unrealizedGainCents)
    }

    @Test
    fun `missing price leaves market value and unrealized null`() {
        val h = computeHoldings(listOf(buy(1, "BBB", 2.0, 10_000)), mapOf("AAA" to 100L)).single()
        assertNull(h.priceCents)
        assertNull(h.marketValueCents)
        assertNull(h.unrealizedGainCents)
        assertEquals(10_000L, h.costCents)
    }

    @Test
    fun `ticker match ignores case and surrounding spaces`() {
        val trades = listOf(
            buy(1, " aaa ", 1.0, 100),
            buy(2, "AAA", 1.0, 300),
            sell(3, "Aaa", 1.0, 250),
        )
        val holdings = computeHoldings(trades, mapOf(" AAA " to 150L))
        assertEquals(1, holdings.size)
        val h = holdings.single()
        assertEquals("aaa", h.ticker)
        assertEquals(1.0, h.quantity, 1e-9)
        assertEquals(200L, h.costCents)
        assertEquals(50L, h.realizedGainCents)
        assertEquals(150L, h.marketValueCents)
    }

    @Test
    fun `oversell is clamped to held quantity and proceeds still count`() {
        val h = computeHoldings(listOf(buy(1, "AAA", 2.0, 200), sell(2, "AAA", 5.0, 900)), emptyMap()).single()
        assertEquals(0.0, h.quantity, 0.0)
        assertEquals(0L, h.costCents)
        assertEquals(700L, h.realizedGainCents)
    }

    @Test
    fun `holdings are sorted by ticker`() {
        val holdings = computeHoldings(listOf(buy(1, "CCC", 1.0, 1), buy(1, "AAA", 1.0, 1)), emptyMap())
        assertEquals(listOf("AAA", "CCC"), holdings.map { it.ticker })
    }

    @Test
    fun `portfolio totals sum open positions and all realized gains`() {
        val holdings = listOf(
            Holding("AAA", 15.0, 225_000, 25_000, 20_000, 300_000, 75_000),
            Holding("BBB", 2.0, 10_000, 0, null, null, null),
            Holding("CCC", 0.0, 0, 10_000, 500, 0, 0),
        )
        val totals = portfolioTotals(holdings)
        assertEquals(235_000L, totals.openCostCents)
        assertEquals(300_000L, totals.marketValueCents)
        assertTrue(totals.hasUnpricedOpen)
        assertEquals(35_000L, totals.realizedGainCents)
    }

    @Test
    fun `portfolio totals without unpriced open holdings`() {
        val totals = portfolioTotals(listOf(Holding("AAA", 1.0, 100, 0, 150, 150, 50)))
        assertEquals(false, totals.hasUnpricedOpen)
        assertEquals(150L, totals.marketValueCents)
    }

    @Test
    fun `sale gains follow average cost and match realized gain`() {
        val trades = listOf(
            buy(1, "AAA", 10.0, 10_000),
            Trade(LocalDate.of(2026, 1, 2), "aaa", TradeSide.SELL, 4.0, 6_000, "", id = 7),
            sell(3, "AAA", 6.0, 5_400),
        )
        val gains = saleGains(trades)
        assertEquals(listOf(2_000L, -600L), gains.map { it.gainCents })
        assertEquals(7L, gains.first().tradeId)
        assertEquals("AAA", gains.last().ticker)
        assertEquals(computeHoldings(trades, emptyMap()).single().realizedGainCents, gains.sumOf { it.gainCents })
    }

    @Test
    fun `oversell is clamped in sale gains like in holdings`() {
        val trades = listOf(buy(1, "AAA", 10.0, 100_000), sell(2, "AAA", 12.0, 130_000))
        val gains = saleGains(trades)
        assertEquals(listOf(30_000L), gains.map { it.gainCents })
        assertEquals(30_000L, computeHoldings(trades, emptyMap()).single().realizedGainCents)
    }

    @Test
    fun `realized cost is the average cost of the shares sold`() {
        val holdings = computeHoldings(
            listOf(
                buy(1, "AAA", 10.0, 100_000),
                buy(2, "AAA", 10.0, 140_000),
                sell(3, "AAA", 5.0, 90_000),
                buy(1, "BBB", 4.0, 40_000),
                sell(2, "BBB", 4.0, 30_000),
            ),
            emptyMap(),
        ).associateBy { it.ticker }
        // Average 12000 per share; 5 sold cost 60000 and gained 30000.
        assertEquals(60_000L, holdings.getValue("AAA").realizedCostCents)
        assertEquals(30_000L, holdings.getValue("AAA").realizedGainCents)
        assertEquals(40_000L, holdings.getValue("BBB").realizedCostCents)
        assertEquals(-10_000L, holdings.getValue("BBB").realizedGainCents)
        assertEquals(0.0, holdings.getValue("BBB").quantity, 0.0)
    }

    @Test
    fun averagePriceIsCostOverQuantity() {
        val holding = computeHoldings(
            listOf(buy(1, "AAA", 10.0, 100_000), buy(2, "AAA", 1.0, 20_000)),
            emptyMap(),
        ).single()
        // 120000 over 11 shares is 10909.09 cents.
        assertEquals(10_909L, averagePriceCents(holding.costCents, holding.quantity))
    }

    @Test
    fun averagePriceAfterPartialSellUsesRemainingCostAndQuantity() {
        val holding = computeHoldings(
            listOf(buy(1, "AAA", 10.0, 100_000), buy(2, "AAA", 1.0, 20_000), sell(3, "AAA", 5.0, 60_000)),
            emptyMap(),
        ).single()
        // The sale removes 54545 of 120000; 65455 over 6 shares is 10909.17 cents.
        assertEquals(6.0, holding.quantity, 1e-9)
        assertEquals(65_455L, holding.costCents)
        assertEquals(10_909L, averagePriceCents(holding.costCents, holding.quantity))
    }

    @Test
    fun averagePriceIsNullWithoutShares() {
        assertNull(averagePriceCents(100_000L, 0.0))
        assertNull(averagePriceCents(100_000L, -1.0))
    }

    @Test
    fun averagePriceIsNullWhenItRoundsToZeroCents() {
        assertNull(averagePriceCents(1L, 3.0))
        assertNull(averagePriceCents(0L, 5.0))
    }

    @Test
    fun averagePriceRoundsHalfUp() {
        // 5 over 2 is 2.5 cents: HALF_UP gives 3, not 2.
        assertEquals(3L, averagePriceCents(5L, 2.0))
    }
}
