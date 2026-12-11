package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.model.PortfolioTotals
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.Trade
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Synthetic trades only: tickers, quantities and amounts are invented. */
@RunWith(RobolectricTestRunner::class)
class TradeRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository
    private val day = LocalDate.of(2031, 5, 10)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        repo = AccountingRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun buyLowersAndSellRaisesTheStoreBalance() = runTest {
        repo.addTrade(day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "", Store.BANK)
        assertEquals(-10_000L, balance(Store.BANK))

        repo.addTrade(day, "SYNTH", TradeSide.SELL, 4.0, 4_000, "", Store.BANK)
        assertEquals(-6_000L, balance(Store.BANK))

        // Balance-only movements: no category, not counted as spending or earnings.
        val movements = db.expenseDao().getAll()
        assertEquals(listOf(TxKind.TRANSFER, TxKind.TRANSFER), movements.map { it.kind })
        assertEquals(listOf(-10_000L, 4_000L), movements.map { it.amountCents })
        assertTrue(movements.all { it.categoryId == null && it.source == Source.MANUAL && it.store == Store.BANK })
        assertTrue(db.expenseDao().observeRange(day, day, null, null).first().isEmpty())

        // Newest first: the sale, then the purchase, each linked to its movement.
        val trades = repo.observeTrades().first()
        assertEquals(listOf(TradeSide.SELL, TradeSide.BUY), trades.map { it.side })
        assertEquals(listOf(movements[1].id, movements[0].id), trades.map { it.movementId })
    }

    @Test
    fun updateChangesTradeAndMovementTogether() = runTest {
        repo.addTrade(day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "", Store.BANK)
        val sellId = repo.addTrade(day, "SYNTH", TradeSide.SELL, 4.0, 4_000, "", Store.BANK)

        repo.updateTrade(sellId, day, "SYNTH", TradeSide.SELL, 4.0, 4_500, "fixed", Store.CASH)

        assertEquals(mapOf(Store.BANK to -10_000L, Store.CASH to 4_500L), repo.observeBalances().first())
        val sell = db.tradeDao().getById(sellId)!!
        assertEquals(4_500L, sell.amountCents)
        assertEquals("fixed", sell.note)
        assertEquals(4_500L, db.expenseDao().getById(sell.movementId!!)!!.amountCents)
    }

    @Test
    fun deleteRemovesMovementAndRestoresBalance() = runTest {
        val buyId = repo.addTrade(day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "", Store.BANK)
        val sellId = repo.addTrade(day, "SYNTH", TradeSide.SELL, 4.0, 4_000, "", Store.BANK)

        repo.deleteTrade(buyId)
        assertEquals(4_000L, balance(Store.BANK))

        repo.deleteTrade(sellId)
        assertEquals(0L, balance(Store.BANK))
        assertTrue(db.expenseDao().getAll().isEmpty())
        assertTrue(repo.observeTrades().first().isEmpty())
    }

    @Test
    fun invalidTradesAreRefused() = runTest {
        rejects { repo.addTrade(day, "  ", TradeSide.BUY, 1.0, 100, "", Store.BANK) }
        rejects { repo.addTrade(day, "SYNTH", TradeSide.BUY, 0.0, 100, "", Store.BANK) }
        rejects { repo.addTrade(day, "SYNTH", TradeSide.BUY, 1.0, 0, "", Store.BANK) }
        assertTrue(repo.observeTrades().first().isEmpty())
        assertTrue(db.expenseDao().getAll().isEmpty())
    }

    @Test
    fun replaceImportedTradesKeepsManualTradesAndAddsNoMovements() = runTest {
        repo.addTrade(day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "manual", Store.BANK)
        val imported = listOf(
            Trade(day, "ALPHA", TradeSide.BUY, 2.0, 2_000, ""),
            Trade(day, "ALPHA", TradeSide.SELL, 1.0, 1_200, ""),
        )
        repo.replaceImportedTrades(imported)
        repo.replaceImportedTrades(imported.take(1))

        val trades = repo.observeTrades().first()
        assertEquals(2, trades.size)
        assertTrue(trades.any { it.source == Source.MANUAL && it.note == "manual" && it.movementId != null })
        val importedRows = trades.filter { it.source == Source.IMPORT }
        assertEquals(listOf(TradeSide.BUY), importedRows.map { it.side })
        assertTrue(importedRows.all { it.movementId == null })
        // Only the manual purchase has a movement; the imported trades add no balance change.
        assertEquals(1, db.expenseDao().getAll().size)
        assertEquals(-10_000L, balance(Store.BANK))
    }

    @Test
    fun holdingsUseAverageCostAndManualPrice() = runTest {
        repo.addTrade(day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "", Store.BANK)
        repo.addTrade(day.plusDays(1), "SYNTH", TradeSide.SELL, 4.0, 5_000, "", Store.BANK)
        repo.setPrice(" synth ", 1_500, day)

        val holding = repo.observeHoldings().first().single()
        assertEquals(6.0, holding.quantity, 1e-9)
        assertEquals(6_000L, holding.costCents)
        assertEquals(1_000L, holding.realizedGainCents)
        assertEquals(1_500L, holding.priceCents)
        assertEquals(9_000L, holding.marketValueCents)
        assertEquals(3_000L, holding.unrealizedGainCents)
        assertEquals(PortfolioTotals(6_000L, 9_000L, unpricedCostCents = 0L, hasUnpricedOpen = false, realizedGainCents = 1_000L), repo.observePortfolioTotals().first())
        assertEquals(listOf("SYNTH"), repo.observePrices().first().map { it.ticker })
    }

    @Test
    fun giftIsAStockPurchaseWithoutAnAccountMovement() = runTest {
        repo.addTrade(day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "gift", null)

        assertTrue(db.expenseDao().getAll().isEmpty())
        assertTrue(repo.observeBalances().first().values.all { it == 0L })
        val trade = repo.observeTrades().first().single()
        assertTrue(trade.isGift)
        assertNull(trade.movementId)
        val holding = repo.observeHoldings().first().single()
        assertEquals(10.0, holding.quantity, 1e-9)
        assertEquals(10_000L, holding.costCents)
    }

    @Test
    fun giftSaleIsRefused() = runTest {
        rejects { repo.addTrade(day, "SYNTH", TradeSide.SELL, 1.0, 900, "", null) }
        assertTrue(repo.observeTrades().first().isEmpty())
    }

    @Test
    fun updatingAGiftToAStoreAddsItsMovement() = runTest {
        val id = repo.addTrade(day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "", null)

        repo.updateTrade(id, day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "", Store.BANK)

        val trade = db.tradeDao().getById(id)!!
        assertFalse(trade.isGift)
        val movement = db.expenseDao().getById(trade.movementId!!)!!
        assertEquals(-10_000L, movement.amountCents)
        assertEquals(Store.BANK, movement.store)
        assertEquals(TxKind.TRANSFER, movement.kind)
        assertEquals(-10_000L, balance(Store.BANK))
    }

    @Test
    fun updatingATradeToAGiftRemovesItsMovement() = runTest {
        val id = repo.addTrade(day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "", Store.BANK)

        repo.updateTrade(id, day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "", null)

        assertNull(db.tradeDao().getById(id)!!.movementId)
        assertTrue(repo.observeTrades().first().single().isGift)
        assertTrue(db.expenseDao().getAll().isEmpty())
        assertEquals(0L, balance(Store.BANK))
    }

    @Test
    fun deletingAGiftRemovesTheTrade() = runTest {
        val id = repo.addTrade(day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "", null)

        repo.deleteTrade(id)

        assertTrue(repo.observeTrades().first().isEmpty())
        assertTrue(db.expenseDao().getAll().isEmpty())
    }

    private suspend fun balance(store: Store): Long? = repo.observeBalances().first()[store]

    private suspend fun rejects(block: suspend () -> Unit) {
        try {
            block()
        } catch (expected: IllegalArgumentException) {
            return
        }
        fail("expected IllegalArgumentException")
    }
}
