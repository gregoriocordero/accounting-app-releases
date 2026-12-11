package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.importer.ImportedExpense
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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Imported trades linked to their bank rows (Titoli row). Synthetic data only. */
@RunWith(RobolectricTestRunner::class)
class ImportedTradeLinkTest {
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

    private fun bankRow(titoliRow: Int, cents: Long) = ImportedExpense(
        date = day,
        amountCents = cents,
        description = "SYNTH LINE",
        categoryTarget = null,
        store = Store.BANK,
        method = PaymentMethod.DIRECT,
        sourceRef = "synthetic!B$titoliRow",
        kind = TxKind.TRANSFER,
        titoliRow = titoliRow,
    )

    private suspend fun balance(store: Store): Long? = repo.observeBalances().first()[store]

    private suspend fun tradeOf(side: TradeSide) = repo.observeTrades().first().single { it.side == side }

    @Test
    fun importLinksEachTradeToItsBankRow() = runTest {
        repo.replaceImported(
            listOf(bankRow(5, -10_000), bankRow(91, 4_000)),
            emptyList(),
            listOf(
                Trade(day, "ALPHA", TradeSide.BUY, 2.0, 10_000, ""),
                Trade(day, "ALPHA", TradeSide.SELL, 1.0, 4_000, ""),
            ),
            listOf(5, 91),
        )

        val trades = repo.observeTrades().first()
        assertTrue(trades.all { it.source == Source.IMPORT && it.movementId != null })
        val movements = db.expenseDao().getAll().associateBy { it.id }
        assertEquals(-10_000L, movements.getValue(tradeOf(TradeSide.BUY).movementId!!).amountCents)
        assertEquals(4_000L, movements.getValue(tradeOf(TradeSide.SELL).movementId!!).amountCents)
        assertEquals(-6_000L, balance(Store.BANK))
    }

    @Test
    fun editingALinkedImportedTradeChangesTheBankBalance() = runTest {
        repo.replaceImported(
            listOf(bankRow(5, -10_000)),
            emptyList(),
            listOf(Trade(day, "ALPHA", TradeSide.BUY, 2.0, 10_000, "")),
            listOf(5),
        )
        val buy = tradeOf(TradeSide.BUY)

        repo.updateTrade(buy.id, day, "ALPHA", TradeSide.BUY, 2.0, 12_000, "", Store.BANK)

        assertEquals(-12_000L, balance(Store.BANK))
        assertEquals(12_000L, tradeOf(TradeSide.BUY).amountCents)
    }

    @Test
    fun aLinkedImportedTradeCannotBecomeAGift() = runTest {
        repo.replaceImported(
            listOf(bankRow(5, -10_000)),
            emptyList(),
            listOf(Trade(day, "ALPHA", TradeSide.BUY, 2.0, 10_000, "")),
            listOf(5),
        )
        val buy = tradeOf(TradeSide.BUY)

        try {
            repo.updateTrade(buy.id, day, "ALPHA", TradeSide.BUY, 2.0, 10_000, "", null)
            fail("expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Refused: the trade keeps its bank row.
        }
        assertTrue(tradeOf(TradeSide.BUY).movementId != null)
        assertEquals(-10_000L, balance(Store.BANK))
    }

    @Test
    fun deletingALinkedImportedTradeRemovesItsBankRow() = runTest {
        repo.replaceImported(
            listOf(bankRow(5, -10_000)),
            emptyList(),
            listOf(Trade(day, "ALPHA", TradeSide.BUY, 2.0, 10_000, "")),
            listOf(5),
        )

        repo.deleteTrade(tradeOf(TradeSide.BUY).id)

        assertTrue(repo.observeTrades().first().isEmpty())
        assertTrue(db.expenseDao().getAll().isEmpty())
        assertEquals(0L, balance(Store.BANK) ?: 0L)
    }

    @Test
    fun unlinkedImportedTradeCannotBeChanged() = runTest {
        repo.replaceImported(
            emptyList(),
            emptyList(),
            listOf(Trade(day, "BETA", TradeSide.BUY, 1.0, 500, "")),
            listOf(7),
        )
        val beta = tradeOf(TradeSide.BUY)
        assertEquals(null, beta.movementId)

        try {
            repo.updateTrade(beta.id, day, "BETA", TradeSide.BUY, 1.0, 600, "", Store.BANK)
            fail("unlinked imported trade was changed")
        } catch (expected: IllegalArgumentException) {
            // expected: imported trades without a bank row cannot change
        }
        assertEquals(500L, tradeOf(TradeSide.BUY).amountCents)
    }

    @Test
    fun twoRowsForTheSameTitoliRowLinkOnlyTheFirst() = runTest {
        repo.replaceImported(
            listOf(bankRow(5, -10_000), bankRow(5, -10_000)),
            emptyList(),
            listOf(Trade(day, "ALPHA", TradeSide.BUY, 2.0, 10_000, "")),
            listOf(5),
        )
        val first = db.expenseDao().getAll().first()

        assertEquals(first.id, tradeOf(TradeSide.BUY).movementId)
        // Deleting the trade removes only the linked (first) row; the second row stays.
        repo.deleteTrade(tradeOf(TradeSide.BUY).id)
        assertEquals(-10_000L, balance(Store.BANK))
        assertEquals(1, db.expenseDao().getAll().size)
    }

    @Test
    fun reimportReplacesTradesAndBankRowsWithoutLeftovers_andKeepsManualRows() = runTest {
        repo.addTrade(day, "MANUAL", TradeSide.BUY, 1.0, 3_000, "", Store.BANK)
        repo.replaceImported(
            listOf(bankRow(5, -10_000), bankRow(91, 4_000)),
            emptyList(),
            listOf(
                Trade(day, "ALPHA", TradeSide.BUY, 2.0, 10_000, ""),
                Trade(day, "ALPHA", TradeSide.SELL, 1.0, 4_000, ""),
            ),
            listOf(5, 91),
        )

        repo.replaceImported(listOf(bankRow(7, -2_500)), emptyList(), listOf(Trade(day, "BETA", TradeSide.BUY, 1.0, 2_500, "")), listOf(7))

        val trades = repo.observeTrades().first()
        assertEquals(setOf("MANUAL", "BETA"), trades.map { it.ticker }.toSet())
        assertTrue(trades.single { it.ticker == "BETA" }.movementId != null)
        assertEquals(Source.MANUAL, trades.single { it.ticker == "MANUAL" }.source)
        assertEquals(
            listOf(Source.MANUAL, Source.IMPORT),
            db.expenseDao().getAll().map { it.source }.distinct(),
        )
        assertEquals(2, db.expenseDao().getAll().size) // manual movement + one import row
        assertEquals(-5_500L, balance(Store.BANK))
    }
}
