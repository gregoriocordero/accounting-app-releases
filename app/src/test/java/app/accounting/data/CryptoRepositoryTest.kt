package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.model.AssetClass
import app.accounting.model.CryptoTransfer
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.Trade
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Synthetic crypto and stock rows only: coins, amounts and notes are invented. */
@RunWith(RobolectricTestRunner::class)
class CryptoRepositoryTest {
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

    private suspend fun expectFailure(type: Class<out Throwable>, block: suspend () -> Unit) {
        try {
            block()
        } catch (expected: Throwable) {
            if (type.isInstance(expected)) return
            throw expected
        }
        fail("expected ${type.simpleName}")
    }

    @Test
    fun cryptoTradeHasNoMovementAndStaysOutOfStockFigures() = runTest {
        val id = repo.addCryptoTrade(day, "SYNTHCOIN", TradeSide.BUY, 2.0, 8_000, "synthetic")

        val trade = db.tradeDao().getById(id)!!
        assertEquals(AssetClass.CRYPTO, trade.asset)
        assertEquals(Source.MANUAL, trade.source)
        assertNull(trade.movementId)
        assertTrue(db.expenseDao().getAll().isEmpty())

        assertTrue(repo.observeHoldings().first().isEmpty())
        assertEquals(1, repo.observeHoldings(AssetClass.CRYPTO).first().size)
        assertTrue(repo.observeTrades().first().isEmpty())
        assertEquals(listOf(id), repo.observeTrades(AssetClass.CRYPTO).first().map { it.id })
    }

    @Test
    fun cryptoSaleGainIsNotASaleGain() = runTest {
        repo.addCryptoTrade(day, "SYNTHCOIN", TradeSide.BUY, 10.0, 10_000, "")
        repo.addCryptoTrade(day, "SYNTHCOIN", TradeSide.SELL, 4.0, 6_000, "")
        repo.addTrade(day, "SYNTH", TradeSide.BUY, 10.0, 10_000, "", Store.BANK)
        val stockSell = repo.addTrade(day, "SYNTH", TradeSide.SELL, 4.0, 6_000, "", Store.BANK)

        val gains = repo.observeSaleGains().first()
        assertEquals(listOf(stockSell), gains.map { it.gain.tradeId })
        assertEquals(2_000L, gains.single().gain.gainCents)
    }

    @Test
    fun updateCryptoTradeChangesFields() = runTest {
        val id = repo.addCryptoTrade(day, "SYNTHCOIN", TradeSide.BUY, 2.0, 8_000, "")

        repo.updateCryptoTrade(id, day.plusDays(1), " SYNTHCOIN2 ", TradeSide.SELL, 1.5, 6_000, " fixed ")

        val trade = db.tradeDao().getById(id)!!
        assertEquals(day.plusDays(1), trade.date)
        assertEquals("SYNTHCOIN2", trade.ticker)
        assertEquals(TradeSide.SELL, trade.side)
        assertEquals(1.5, trade.quantity, 0.0)
        assertEquals(6_000L, trade.amountCents)
        assertEquals("fixed", trade.note)
        assertEquals(AssetClass.CRYPTO, trade.asset)
    }

    @Test
    fun updateCryptoTradeRefusesImportedAndStockTrades() = runTest {
        repo.replaceImported(
            expenses = emptyList(),
            rules = emptyList(),
            cryptoTrades = listOf(Trade(day, "SYNTHCOIN", TradeSide.BUY, 1.0, 1_000, "")),
        )
        val imported = repo.observeTrades(AssetClass.CRYPTO).first().single()
        expectFailure(IllegalArgumentException::class.java) { repo.updateCryptoTrade(imported.id, day, "SYNTHCOIN", TradeSide.BUY, 1.0, 1_500, "") }

        repo.addTrade(day, "SYNTH", TradeSide.BUY, 1.0, 1_000, "", Store.BANK)
        val stock = repo.observeTrades().first().single()
        expectFailure(IllegalArgumentException::class.java) { repo.updateCryptoTrade(stock.id, day, "SYNTH", TradeSide.BUY, 1.0, 1_500, "") }
    }

    @Test
    fun cryptoDepositMovesMoneyOutOfTheBankAndWithdrawalBackIn() = runTest {
        val depositId = repo.addCryptoTransfer(day, 50_000, "synthetic deposit", Store.BANK)
        assertEquals(-50_000L, repo.observeBalances().first()[Store.BANK])

        val movement = db.expenseDao().getById(repo.getCryptoTransfer(depositId)!!.movementId!!)!!
        assertEquals(TxKind.TRANSFER, movement.kind)
        assertEquals(-50_000L, movement.amountCents)
        assertEquals(Store.BANK, movement.store)

        repo.addCryptoTransfer(day, -20_000, "synthetic withdrawal", Store.BANK)
        assertEquals(-30_000L, repo.observeBalances().first()[Store.BANK])
    }

    @Test
    fun updateCryptoTransferChangesMovementDateAndStore() = runTest {
        val id = repo.addCryptoTransfer(day, 50_000, "", Store.BANK)

        repo.updateCryptoTransfer(id, day.plusDays(2), 40_000, " changed ", Store.CASH)

        val transfer = repo.getCryptoTransfer(id)!!
        assertEquals(40_000L, transfer.amountCents)
        assertEquals("changed", transfer.note)
        val movement = db.expenseDao().getById(transfer.movementId!!)!!
        assertEquals(-40_000L, movement.amountCents)
        assertEquals(day.plusDays(2), movement.date)
        assertEquals(Store.CASH, movement.store)
        assertEquals(0L, repo.observeBalances().first()[Store.BANK])
        assertEquals(-40_000L, repo.observeBalances().first()[Store.CASH])
    }

    @Test
    fun deleteCryptoTransferRemovesBothRows() = runTest {
        val id = repo.addCryptoTransfer(day, 50_000, "", Store.BANK)
        val movementId = repo.getCryptoTransfer(id)!!.movementId!!

        repo.deleteCryptoTransfer(id)

        assertNull(repo.getCryptoTransfer(id))
        assertNull(db.expenseDao().getById(movementId))
        assertEquals(0L, repo.observeBalances().first()[Store.BANK])
    }

    @Test
    fun movementOfCryptoTransferCannotBeUpdatedOrDeleted() = runTest {
        val id = repo.addCryptoTransfer(day, 50_000, "", Store.BANK)
        val movement = db.expenseDao().getById(repo.getCryptoTransfer(id)!!.movementId!!)!!

        expectFailure(IllegalStateException::class.java) { repo.updateExpense(movement.copy(amountCents = 1)) }
        expectFailure(IllegalStateException::class.java) { repo.deleteExpense(movement) }
        assertEquals(-50_000L, db.expenseDao().getById(movement.id)!!.amountCents)
    }

    @Test
    fun observeExchangeCashSumsTransfersAndCryptoTradesOfTheMainCurrency() = runTest {
        repo.addCryptoTransfer(day, 50_000, "", Store.BANK)
        repo.addCryptoTransfer(day, -20_000, "", Store.BANK)
        repo.addCryptoTrade(day, "SYNTHCOIN", TradeSide.BUY, 10.0, 10_000, "")
        repo.addCryptoTrade(day, "SYNTHCOIN", TradeSide.SELL, 4.0, 4_000, "")

        val cash = repo.observeExchangeCash().first().byCurrency.getValue("EUR")

        assertEquals(50_000L, cash.depositedCents)
        assertEquals(20_000L, cash.withdrawnCents)
        assertEquals(10_000L, cash.boughtCents)
        assertEquals(4_000L, cash.soldCents)
        assertEquals(24_000L, cash.cashCents)
    }

    @Test
    fun importStoresCryptoRowsAndSecondImportReplacesThem() = runTest {
        repo.replaceImported(
            expenses = emptyList(),
            rules = emptyList(),
            cryptoTrades = listOf(Trade(day, "SYNTHCOIN", TradeSide.BUY, 1.0, 1_000, "")),
            cryptoTransfers = listOf(CryptoTransfer(day, 30_000, "synthetic")),
        )
        val imported = repo.observeTrades(AssetClass.CRYPTO).first().single()
        assertEquals(Source.IMPORT, imported.source)
        assertNull(imported.movementId)
        assertEquals(30_000L, repo.observeCryptoTransfers().first().single().amountCents)
        assertEquals(Source.IMPORT, repo.observeCryptoTransfers().first().single().source)

        repo.replaceImported(
            expenses = emptyList(),
            rules = emptyList(),
            cryptoTrades = listOf(Trade(day, "SYNTHCOIN2", TradeSide.SELL, 2.0, 2_500, "")),
            cryptoTransfers = listOf(CryptoTransfer(day, -5_000, "")),
        )
        assertEquals(listOf("SYNTHCOIN2"), repo.observeTrades(AssetClass.CRYPTO).first().map { it.ticker })
        assertEquals(listOf(-5_000L), repo.observeCryptoTransfers().first().map { it.amountCents })
    }

    @Test
    fun manualCryptoRowsSurviveImports() = runTest {
        repo.addCryptoTrade(day, "SYNTHCOIN", TradeSide.BUY, 1.0, 1_000, "manual")
        repo.addCryptoTransfer(day, 7_000, "manual", Store.POSTAL)

        repo.replaceImported(
            expenses = emptyList(),
            rules = emptyList(),
            cryptoTrades = listOf(Trade(day, "SYNTHCOIN", TradeSide.BUY, 2.0, 2_000, "")),
            cryptoTransfers = listOf(CryptoTransfer(day, 9_000, "")),
        )
        repo.replaceImported(emptyList(), emptyList())

        val trades = repo.observeTrades(AssetClass.CRYPTO).first()
        assertEquals(listOf("manual"), trades.map { it.note })
        assertEquals(listOf(Source.MANUAL), trades.map { it.source })
        val transfers = repo.observeCryptoTransfers().first()
        assertEquals(listOf(7_000L), transfers.map { it.amountCents })
        assertEquals(listOf(Source.MANUAL), transfers.map { it.source })
        assertEquals(-7_000L, repo.observeBalances().first()[Store.POSTAL])
    }

    @Test
    fun hasStoredDataIsFalseUntilARowBudgetOrPriceIsStored() = runTest {
        assertFalse(repo.hasStoredData())
        repo.addCryptoTransfer(day, 1_000, "", Store.BANK)
        assertTrue(repo.hasStoredData())
    }
}

