package app.accounting.ui

import app.accounting.model.TradeSide
import org.junit.Assert.assertEquals
import org.junit.Test

/** The exchange cash after a coin trade (plain JVM): the warning in the trade form is shown when this is below zero. */
class CryptoCashWarningTest {

    @Test
    fun newBuyTakesItsAmountOutOfTheCash() {
        assertEquals(10_000L, cashAfterCoinTrade(20_000L, null, 0L, TradeSide.BUY, 10_000L))
        assertEquals(-10_000L, cashAfterCoinTrade(0L, null, 0L, TradeSide.BUY, 10_000L))
    }

    @Test
    fun enoughCashLeavesNoNegativeResult() {
        assertEquals(6_000L, cashAfterCoinTrade(10_000L, null, 0L, TradeSide.BUY, 4_000L))
    }

    @Test
    fun editedBuyWithLargerAmountReplacesTheStoredOne() {
        // Deposit 100.00, stored buy 50.00 (cash 50.00); changed to a buy of 120.00 gives -20.00.
        assertEquals(-2_000L, cashAfterCoinTrade(5_000L, TradeSide.BUY, 5_000L, TradeSide.BUY, 12_000L))
    }

    @Test
    fun editedSellChangedToBuyRemovesTheSaleAndTakesTheBuy() {
        // Stored sale of 30.00 (cash 10.00); changed to a buy of 20.00 gives 10.00 - 30.00 - 20.00 = -40.00.
        assertEquals(-4_000L, cashAfterCoinTrade(1_000L, TradeSide.SELL, 3_000L, TradeSide.BUY, 2_000L))
    }
}
