package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.importer.ImportedExpense
import app.accounting.market.DayRate
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Synthetic data only. Bugs found while changing the main currency; each test failed before its fix. */
@RunWith(RobolectricTestRunner::class)
class CurrencyBugFixesTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    private val d = { y: Int, m: Int, day: Int -> LocalDate.of(y, m, day) }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = AccountingRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun rate(currency: String, date: LocalDate, perUsd: Double) =
        db.rateDao().upsertAll(listOf(RateEntity(currency, date, perUsd)))

    @Test
    fun importedOpeningReplacesOnlyTheEuroManualOpening() = runTest {
        repo.setOpeningBalance(Store.BANK, 1_000, d(2031, 1, 1))
        repo.setOpeningBalance(Store.BANK, 2_000, d(2031, 1, 1), currency = "USD", mainCents = 1_800)

        repo.replaceImported(
            listOf(
                ImportedExpense(
                    date = d(2031, 1, 1), amountCents = 5_000, description = "Opening", categoryTarget = null,
                    store = Store.BANK, method = PaymentMethod.DIRECT, sourceRef = "Opening!1", kind = TxKind.OPENING,
                ),
            ),
            rules = emptyList(),
        )

        val manual = db.expenseDao().getAll().filter { it.kind == TxKind.OPENING && it.source == Source.MANUAL }
        assertEquals(listOf("USD"), manual.map { it.currency })
        assertEquals(2_000L, manual.single().nativeCents)
    }

    @Test
    fun aTransferLegWithAZeroMainAmountKeepsItsDirection() = runTest {
        // 100 dong is less than half a cent of euro: the dong row has amountCents 0.
        rate("EUR", d(2031, 3, 1), 0.9)
        rate("VND", d(2031, 3, 1), 25_000.0)
        val dong = repo.addAccount("Dong account")
        repo.addAccountTransfer(
            AccountTransfer(
                date = d(2031, 3, 5), amountCents = 1, description = "to bank",
                from = dong, to = Store.BANK, sent = ForeignAmount("VND", 100),
            ),
        )
        val out = db.expenseDao().getAll().single { it.store == dong }
        assertEquals(0L, out.amountCents)

        val seen = repo.getAccountTransfer(out.id)!!
        assertEquals(dong, seen.from)
        assertEquals(Store.BANK, seen.to)

        repo.updateAccountTransfer(out.id, seen.copy(sent = ForeignAmount("VND", 200)))
        val after = db.expenseDao().getById(out.id)!!
        assertEquals(dong, after.store)
        assertEquals(-200L, after.nativeCents)
    }

    @Test
    fun aFutureEntryNeverAsksForARangeStartingAfterToday() = runTest {
        val today = d(2031, 3, 20)
        val asked = mutableListOf<LocalDate>()
        val fetch: RateFetch = { _, from, _ ->
            asked += from
            emptyList<DayRate>()
        }
        db.expenseDao().insert(
            ExpenseEntity(
                date = d(2031, 4, 15), amountCents = 10, description = "synthetic", categoryId = null, store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                currency = "JPY", nativeCents = 1_000, rateState = RateState.PROVISIONAL,
            ),
        )

        repo.refreshRates(today, fetch)
        repo.ensureRates("GBP", d(2031, 4, 15), today, fetch)

        // Refresh asks for JPY and EUR; ensureRates for GBP and, as it has no EUR rate, EUR again.
        assertEquals(4, asked.size)
        assertTrue(asked.all { !it.isAfter(today) })
    }
}
