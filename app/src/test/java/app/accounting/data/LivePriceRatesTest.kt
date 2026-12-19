package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.market.DayRate
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/**
 * A live price is the price of now, not a close. Synthetic values: EUR is the main currency, so one USD is worth the
 * EUR rate. 10_000 USD cents is 5_000 cents at 0.5 (the live price of Saturday) and 2_500 at 0.25 (Friday's close).
 */
@RunWith(RobolectricTestRunner::class)
class LivePriceRatesTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    /** 2031-03-22 is a Saturday. */
    private val saturday = LocalDate.of(2031, 3, 22)
    private val friday = saturday.minusDays(1)
    private val sunday = saturday.plusDays(1)
    private val monday = saturday.plusDays(2)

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

    /** Makes USD in use, so a refresh asks for EUR. */
    private suspend fun useUsd() {
        repo.setAccountCurrencies(repo.addAccount("Synthetic"), listOf("USD", "EUR"))
    }

    /** Answers with exactly [days] (EUR closes or live prices), as Yahoo would for the requested window. */
    private fun answer(vararg days: Pair<LocalDate, Double>): RateFetch = { _, from, today ->
        days.filter { !it.first.isBefore(from) && !it.first.isAfter(today) }.map { DayRate(it.first, it.second) }
    }

    /** A USD expense of [usd] cents on [on], converted by the rates stored now. Returns the stored row. */
    private suspend fun usdEntry(on: LocalDate, usd: Long): ExpenseEntity {
        repo.addExpense(
            ExpenseEntity(
                date = on, amountCents = 0, description = "synthetic", categoryId = null, store = Store.BANK,
                method = app.accounting.model.PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
                kind = TxKind.TRANSFER, currency = "USD", nativeCents = usd,
            ),
        )
        return db.expenseDao().getAll().maxBy { it.id }
    }

    private suspend fun storedDates(): List<LocalDate> = db.rateDao().getAll().filter { it.currency == "EUR" }.map { it.date }.sorted()

    private suspend fun storedOn(date: LocalDate): Boolean = date in storedDates()

    @Test
    fun saturdayRefreshStoresTheLivePriceAndHomeUsesIt() = runTest {
        useUsd()
        repo.refreshRates(saturday, answer(friday to 0.25, saturday to 0.5))
        assertTrue(storedOn(saturday))
        assertEquals(0.5, repo.latestRate("USD")!!, 0.0)
    }

    @Test
    fun mondayRefreshRemovesTheLivePriceAndAnEntryOfMondayTakesFridaysCloseFinal() = runTest {
        useUsd()
        repo.refreshRates(saturday, answer(friday to 0.25, saturday to 0.5))
        repo.refreshRates(monday, answer(friday to 0.25, monday to 0.3))
        assertFalse(storedOn(saturday))
        val row = usdEntry(monday, 10_000)
        assertEquals(2_500L, row.amountCents)
        assertEquals(RateState.FINAL, row.rateState)
    }

    @Test
    fun anEntryOfSundayEnteredOnSundayTakesFridaysClose() = runTest {
        useUsd()
        repo.refreshRates(saturday, answer(friday to 0.25, saturday to 0.5))
        repo.refreshRates(sunday, answer(friday to 0.25))
        assertFalse(storedOn(saturday))
        val row = usdEntry(sunday, 10_000)
        assertEquals(2_500L, row.amountCents)
        assertEquals(RateState.FINAL, row.rateState)
    }

    @Test
    fun anEntryOfMondayMadeBeforeTheRefreshIsProvisionalThenTakesFridaysClose() = runTest {
        useUsd()
        repo.refreshRates(saturday, answer(friday to 0.25, saturday to 0.5))
        val before = usdEntry(monday, 10_000)
        assertEquals(5_000L, before.amountCents)
        assertEquals(RateState.PROVISIONAL, before.rateState)

        repo.refreshRates(monday, answer(friday to 0.25, monday to 0.3))

        val after = db.expenseDao().getAll().single { it.id == before.id }
        assertEquals(2_500L, after.amountCents)
        assertEquals(RateState.FINAL, after.rateState)
    }

    @Test
    fun aStoredRowFromTheFirstAnsweredDayOnIsReplacedAndRowsBeforeTheWindowStay() = runTest {
        useUsd()
        val d = { day: Int -> LocalDate.of(2031, 3, day) }
        db.rateDao().upsertAll(listOf(RateEntity("EUR", d(1), 0.1), RateEntity("EUR", d(5), 0.2), RateEntity("EUR", d(10), 0.3), RateEntity("EUR", d(12), 0.4)))

        repo.refreshRates(d(13), answer(d(10) to 0.31, d(11) to 0.32))

        assertEquals(listOf(d(1), d(5), d(10), d(11)), storedDates())
        assertEquals(0.31, db.rateDao().lastBefore("EUR", d(11))!!.perUsd, 0.0)
    }

    @Test
    fun anEmptyAnswerDeletesNothing() = runTest {
        useUsd()
        val d = { day: Int -> LocalDate.of(2031, 3, day) }
        db.rateDao().upsertAll(listOf(RateEntity("EUR", d(1), 0.1), RateEntity("EUR", d(10), 0.3), RateEntity("EUR", d(12), 0.4)))

        repo.refreshRates(d(13), answer())

        assertEquals(listOf(d(1), d(10), d(12)), storedDates())
    }

    @Test
    fun aLiveRowStoredByEnsureRatesIsGoneAfterTheNextRefresh() = runTest {
        useUsd()
        assertTrue(repo.ensureRates("USD", monday, today = saturday, fetch = answer(friday to 0.25, saturday to 0.5)))
        assertTrue(storedOn(saturday))

        repo.refreshRates(monday, answer(friday to 0.25, monday to 0.3))

        assertFalse(storedOn(saturday))
    }
}
