package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.model.PaymentMethod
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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Synthetic trades only: tickers, quantities and amounts are invented. */
@RunWith(RobolectricTestRunner::class)
class TradeMovementGuardTest {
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
    fun getTradeReturnsTheRowOrNull() = runTest {
        val id = repo.addTrade(day, "SYNTH", TradeSide.BUY, 2.0, 2_000, "note", Store.BANK)

        val trade = repo.getTrade(id)!!
        assertEquals("SYNTH", trade.ticker)
        assertEquals("note", trade.note)
        assertNull(repo.getTrade(id + 1000))
    }

    @Test
    fun tradeIdForMovementFindsTheTradeOnlyForItsMovement() = runTest {
        val tradeId = repo.addTrade(day, "SYNTH", TradeSide.BUY, 2.0, 2_000, "", Store.BANK)
        val movementId = repo.getTrade(tradeId)!!.movementId!!

        assertEquals(tradeId, repo.tradeIdForMovement(movementId))
        assertNull(repo.tradeIdForMovement(movementId + 1000))

        // A plain expense is not a trade movement.
        val expenseId = repo.addExpense(manualExpense())
        assertNull(repo.tradeIdForMovement(expenseId))
    }

    @Test
    fun importedTradeHasNoMovementToFind() = runTest {
        repo.replaceImportedTrades(listOf(Trade(day, "SYNTH", TradeSide.BUY, 1.0, 1_000, "")))
        val imported = repo.observeTrades().first().single()

        assertNull(imported.movementId)
        assertTrue(repo.getTrade(imported.id)!!.source == Source.IMPORT)
    }

    @Test
    fun updateExpenseRefusesTheMovementOfATrade() = runTest {
        val tradeId = repo.addTrade(day, "SYNTH", TradeSide.BUY, 2.0, 2_000, "", Store.BANK)
        val movement = db.expenseDao().getById(repo.getTrade(tradeId)!!.movementId!!)!!

        expectIllegalState { repo.updateExpense(movement.copy(amountCents = -1_500L)) }

        // Nothing changed: the trade and its balance still agree.
        assertEquals(-2_000L, db.expenseDao().getById(movement.id)!!.amountCents)
        assertEquals(-2_000L, repo.observeBalances().first()[Store.BANK])
    }

    @Test
    fun deleteExpenseRefusesTheMovementOfATrade() = runTest {
        val tradeId = repo.addTrade(day, "SYNTH", TradeSide.SELL, 1.0, 900, "", Store.CASH)
        val movement = db.expenseDao().getById(repo.getTrade(tradeId)!!.movementId!!)!!

        expectIllegalState { repo.deleteExpense(movement) }

        assertEquals(900L, repo.observeBalances().first()[Store.CASH])
        assertEquals(tradeId, repo.observeTrades().first().single().id)
    }

    @Test
    fun ordinaryExpensesStillUpdateAndDelete() = runTest {
        val id = repo.addExpense(manualExpense())
        val expense = repo.getExpense(id)!!

        repo.updateExpense(expense.copy(amountCents = 1_234L))
        assertEquals(1_234L, repo.getExpense(id)!!.amountCents)

        repo.deleteExpense(repo.getExpense(id)!!)
        assertNull(repo.getExpense(id))
    }

    @Test
    fun tradeOperationsStillWorkThroughTheTrade() = runTest {
        val tradeId = repo.addTrade(day, "SYNTH", TradeSide.BUY, 2.0, 2_000, "", Store.BANK)

        repo.updateTrade(tradeId, day, "SYNTH", TradeSide.BUY, 2.0, 2_500, "fixed", Store.BANK)
        assertEquals(-2_500L, repo.observeBalances().first()[Store.BANK])

        repo.deleteTrade(tradeId)
        assertEquals(0L, repo.observeBalances().first()[Store.BANK])
    }

    private fun manualExpense() = ExpenseEntity(
        date = day,
        amountCents = 500L,
        description = "synthetic",
        categoryId = null,
        store = Store.BANK,
        method = PaymentMethod.DIRECT,
        source = Source.MANUAL,
        sourceRef = null,
        kind = TxKind.TRANSFER,
    )

    private suspend fun expectIllegalState(block: suspend () -> Unit) {
        try {
            block()
        } catch (expected: IllegalStateException) {
            return
        }
        fail("expected IllegalStateException")
    }
}
