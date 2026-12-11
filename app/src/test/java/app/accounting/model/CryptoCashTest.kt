package app.accounting.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Synthetic amounts only. */
class CryptoCashTest {

    private fun trade(side: TradeSide, cents: Long) =
        Trade(LocalDate.of(2036, 2, 1), "SYNTH", side, 1.0, cents, "")

    @Test
    fun `cryptoCash sums deposits withdrawals buys and sells`() {
        val cash = cryptoCash(
            transferAmounts = listOf(10_000L, -2_000L, 5_000L, -500L),
            trades = listOf(trade(TradeSide.BUY, 3_000L), trade(TradeSide.SELL, 1_200L), trade(TradeSide.BUY, 800L)),
        )

        assertEquals(15_000L, cash.depositedCents)
        assertEquals(2_500L, cash.withdrawnCents)
        assertEquals(3_800L, cash.boughtCents)
        assertEquals(1_200L, cash.soldCents)
        assertEquals(9_900L, cash.cashCents)
    }

    @Test
    fun `cashCents is deposited minus withdrawn minus bought plus sold`() {
        val cash = CryptoCash(depositedCents = 100L, withdrawnCents = 30L, boughtCents = 50L, soldCents = 20L)

        assertEquals(40L, cash.cashCents)
    }

    @Test
    fun `cryptoCash of nothing is zero`() {
        assertEquals(CryptoCash(0L, 0L, 0L, 0L), cryptoCash(emptyList(), emptyList()))
    }
}
