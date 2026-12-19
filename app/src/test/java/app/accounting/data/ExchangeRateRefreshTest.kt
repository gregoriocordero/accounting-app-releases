package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.market.DayRate
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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

/** Synthetic data only. The fake fetch stands in for Yahoo Finance: no test touches the network. */
@RunWith(RobolectricTestRunner::class)
class ExchangeRateRefreshTest {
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

    /** Answers like Yahoo would: the closes of [series] between the requested days; null for [failing] codes. */
    private class FakeYahoo(private val series: Map<String, Map<LocalDate, Double>>, private val failing: Set<String> = emptySet()) {
        val requests = mutableListOf<Triple<String, LocalDate, LocalDate>>()
        val fetch: RateFetch = { code, from, today ->
            requests += Triple(code, from, today)
            if (code in failing) {
                null
            } else {
                series[code].orEmpty().filterKeys { !it.isBefore(from) && !it.isAfter(today) }.map { (day, perUsd) -> DayRate(day, perUsd) }
            }
        }
    }

    private suspend fun store(): Store = repo.addAccount("Synthetic")

    /** Makes USD (and the main currency) in use, so a refresh asks for EUR. */
    private suspend fun useUsd(store: Store) = repo.setAccountCurrencies(store, listOf("USD", "EUR"))

    private suspend fun rate(currency: String, date: LocalDate, perUsd: Double) =
        db.rateDao().upsertAll(listOf(RateEntity(currency, date, perUsd)))

    private suspend fun currencyRow(code: String, through: LocalDate?, main: Boolean = false) =
        db.currencyDao().upsertAll(listOf(CurrencyEntity(code, main, through)))

    /** A row in [currency] with its stored booked amount (no rate lookup, for test setups). */
    private suspend fun raw(store: Store, on: LocalDate, currency: String, native: Long, booked: Long, state: RateState = RateState.PROVISIONAL) =
        db.expenseDao().insert(
            ExpenseEntity(
                date = on, amountCents = booked, description = "synthetic", categoryId = null, store = store,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.TRANSFER,
                currency = currency, nativeCents = native, rateState = state,
            ),
        )

    private suspend fun main(store: Store, on: LocalDate, cents: Long) =
        db.expenseDao().insert(
            ExpenseEntity(
                date = on, amountCents = cents, description = "synthetic", categoryId = null, store = store,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.TRANSFER,
            ),
        )

    /** Runs [block] and fails unless it throws an [IllegalArgumentException]. */
    private suspend fun refused(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return
        }
        fail("Expected the change to be refused")
    }

    @Test
    fun noRequestWhenEverythingIsInTheMainCurrency() = runTest {
        val store = store()
        main(store, d(2031, 3, 1), 1_000)
        assertTrue(repo.currenciesInUse().isEmpty())
        val fake = FakeYahoo(emptyMap())
        assertEquals(emptySet<String>(), repo.refreshRates(d(2031, 3, 20), fake.fetch))
        assertTrue(fake.requests.isEmpty())
        assertNull(repo.observeRatesDate().first())
    }

    @Test
    fun firstRefreshAsksFourHundredDaysBackAndSetsRatesThrough() = runTest {
        val store = store()
        useUsd(store)
        raw(store, d(2031, 3, 10), "USD", 10_000, 9_000)
        val today = d(2031, 3, 20)
        val fake = FakeYahoo(mapOf("EUR" to mapOf(d(2031, 2, 1) to 0.9, d(2031, 3, 19) to 0.91, today to 0.92)))

        assertEquals(emptySet<String>(), repo.refreshRates(today, fake.fetch))

        assertEquals(listOf(Triple("EUR", d(2031, 3, 20).minusDays(400), today)), fake.requests)
        assertEquals(today, db.currencyDao().getAll().single { it.code == "EUR" }.ratesThrough)
        assertEquals(0.92, db.rateDao().lastBefore("EUR", d(2031, 3, 21))!!.perUsd, 0.0)
        assertEquals(today, repo.observeRatesDate().first())
    }

    @Test
    fun secondRefreshAsksOnlyFromTenDaysBeforeTheStoredEnd() = runTest {
        val store = store()
        useUsd(store)
        raw(store, d(2031, 3, 10), "USD", 10_000, 9_000)
        val fake = FakeYahoo(mapOf("EUR" to mapOf(d(2031, 2, 1) to 0.9, d(2031, 3, 1) to 0.91)))
        repo.refreshRates(d(2031, 3, 20), fake.fetch)

        repo.refreshRates(d(2031, 3, 21), fake.fetch)

        assertEquals(Triple("EUR", d(2031, 3, 10), d(2031, 3, 21)), fake.requests.last())
    }

    @Test
    fun olderEntryExtendsTheHistory() = runTest {
        val store = store()
        useUsd(store)
        raw(store, d(2031, 3, 10), "USD", 10_000, 9_000)
        val fake = FakeYahoo(mapOf("EUR" to mapOf(d(2031, 3, 1) to 0.9, d(2031, 3, 19) to 0.91)))
        repo.refreshRates(d(2031, 3, 20), fake.fetch)
        raw(store, d(2031, 2, 1), "USD", 10_000, 9_000)

        repo.refreshRates(d(2031, 3, 21), fake.fetch)

        // The entry of 1 February needs the close before it: the history is asked from 10 days before, 22 January.
        assertEquals(Triple("EUR", d(2031, 1, 22), d(2031, 3, 21)), fake.requests.last())
    }

    @Test
    fun aFailingCodeLeavesTheOthersStoredAndItsOwnRatesAsTheyWere() = runTest {
        val store = store()
        repo.setAccountCurrencies(store, listOf("USD", "GBP", "JPY"))
        rate("GBP", d(2031, 3, 1), 0.5)
        currencyRow("GBP", d(2031, 3, 5))
        val fake = FakeYahoo(
            mapOf("EUR" to mapOf(d(2031, 3, 19) to 0.91)),
            failing = setOf("GBP"),
        )

        // GBP fails (null); JPY answers nothing (empty) while nothing is stored for it.
        val failed = repo.refreshRates(d(2031, 3, 20), fake.fetch)

        assertEquals(setOf("GBP", "JPY"), failed)
        assertEquals(0.91, db.rateDao().lastBefore("EUR", d(2031, 3, 20))!!.perUsd, 0.0)
        assertEquals(0.5, db.rateDao().lastBefore("GBP", d(2031, 3, 10))!!.perUsd, 0.0)
        assertEquals(d(2031, 3, 5), db.currencyDao().ratesThrough("GBP"))
        assertNull(db.rateDao().firstDate("JPY"))
    }

    @Test
    fun provisionalRowsBecomeFinalAfterARefresh() = runTest {
        val store = store()
        useUsd(store)
        rate("EUR", d(2031, 3, 10), 0.9)
        currencyRow("EUR", d(2031, 3, 12))
        repo.addExpense(
            ExpenseEntity(
                date = d(2031, 3, 15), amountCents = 0, description = "synthetic", categoryId = null, store = store,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                currency = "USD", nativeCents = 10_000,
            ),
        )
        val before = db.expenseDao().getAll().single { it.currency == "USD" }
        assertEquals(9_000L, before.amountCents)
        assertEquals(RateState.PROVISIONAL, before.rateState)

        val fake = FakeYahoo(mapOf("EUR" to mapOf(d(2031, 3, 10) to 0.9, d(2031, 3, 14) to 0.8, d(2031, 3, 16) to 0.7)))
        repo.refreshRates(d(2031, 3, 16), fake.fetch)

        // The 15th now takes the close of the 14th, and it is final: the 15th is not after the new ratesThrough.
        val after = db.expenseDao().getAll().single { it.currency == "USD" }
        assertEquals(8_000L, after.amountCents)
        assertEquals(RateState.FINAL, after.rateState)
    }

    @Test
    fun theLivePriceOfTodayIsReplacedByItsCloseAndTheNextDayIsRecomputed() = runTest {
        val store = store()
        useUsd(store)
        repo.refreshRates(d(2031, 3, 16), FakeYahoo(mapOf("EUR" to mapOf(d(2031, 3, 16) to 0.7))).fetch)
        repo.addExpense(
            ExpenseEntity(
                date = d(2031, 3, 17), amountCents = 0, description = "synthetic", categoryId = null, store = store,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                currency = "USD", nativeCents = 10_000,
            ),
        )
        assertEquals(7_000L, db.expenseDao().getAll().single { it.currency == "USD" }.amountCents)

        repo.refreshRates(
            d(2031, 3, 17),
            FakeYahoo(mapOf("EUR" to mapOf(d(2031, 3, 16) to 0.75, d(2031, 3, 17) to 0.6))).fetch,
        )

        assertEquals(0.75, db.rateDao().lastBefore("EUR", d(2031, 3, 17))!!.perUsd, 0.0)
        val row = db.expenseDao().getAll().single { it.currency == "USD" }
        assertEquals(7_500L, row.amountCents)
        assertEquals(RateState.FINAL, row.rateState)
    }

    @Test
    fun twoRefreshesStartedTogetherDoNotInterleave() = runTest {
        val store = store()
        useUsd(store)
        val log = mutableListOf<String>()
        val slow: RateFetch = { _, _, today ->
            log += "start $today"
            delay(10)
            log += "end $today"
            listOf(DayRate(today, 0.9))
        }

        coroutineScope {
            val first = async { repo.refreshRates(d(2031, 3, 16), slow) }
            val second = async { repo.refreshRates(d(2031, 3, 17), slow) }
            first.await()
            second.await()
        }

        assertEquals(listOf("start 2031-03-16", "end 2031-03-16", "start 2031-03-17", "end 2031-03-17"), log)
    }

    @Test
    fun ensureRatesFetchesOnlyWhatIsMissing() = runTest {
        val store = store()
        rate("EUR", d(2031, 3, 10), 0.9)
        val today = d(2031, 3, 16)

        // USD needs no request and EUR has a rate before the day: nothing is asked.
        val stored = FakeYahoo(emptyMap())
        assertTrue(repo.ensureRates("USD", d(2031, 3, 15), today, stored.fetch))
        assertTrue(stored.requests.isEmpty())

        // JPY has none: its history is asked from 10 days before the entry.
        val asked = FakeYahoo(mapOf("JPY" to mapOf(d(2031, 3, 10) to 150.0)))
        assertTrue(repo.ensureRates("JPY", d(2031, 3, 15), today, asked.fetch))
        assertEquals(listOf(Triple("JPY", d(2031, 3, 5), today)), asked.requests)

        // No answer: false, and nothing is stored for the currency.
        val none = FakeYahoo(emptyMap(), failing = setOf("GBP"))
        assertFalse(repo.ensureRates("GBP", d(2031, 3, 15), today, none.fetch))
        assertNull(db.rateDao().firstDate("GBP"))
    }

    @Test
    fun trendsBalanceAtMonthEndsWithTwoCurrenciesAndAWeekendMatchesTheTotal() = runTest {
        val store = store()
        db.rateDao().upsertAll(
            listOf(
                RateEntity("EUR", d(2031, 4, 30), 0.9),
                RateEntity("EUR", d(2031, 5, 30), 0.8),
                RateEntity("GBP", d(2031, 4, 30), 0.55),
                RateEntity("GBP", d(2031, 5, 30), 0.5),
            ),
        )
        // 31 May 2031 is a Saturday: the balance of May uses the close of Friday the 30th.
        raw(store, d(2031, 2, 10), "USD", 3_000, 2_500)
        raw(store, d(2031, 4, 10), "USD", 10_000, 9_000)
        raw(store, d(2031, 5, 2), "GBP", 5_000, 6_000)
        main(store, d(2031, 5, 5), -1_000)

        val monthly = repo.observeMonthlyLedger(2031, store).first().associate { it.period to it.endBalanceCents }
        // February and March: no rate is stored yet, so the booked amount counts.
        assertEquals(2_500L, monthly[2])
        assertEquals(2_500L, monthly[3])
        // April: USD at the close of 30 April (0.9); May: every currency at 0.8 (EUR) and GBP at 0.8 / 0.5.
        assertEquals(11_700L, monthly[4])
        assertEquals(17_400L, monthly[5])
        assertEquals(17_400L, monthly[12])
        assertEquals(17_400L, repo.observeYearlyLedger(store).first().single().endBalanceCents)

        val total = repo.observeTotalBalance().first()
        assertEquals(17_400L, total.cents)
        assertEquals(monthly[12], total.cents)
        assertTrue(total.missing.isEmpty())
    }

    @Test
    fun totalBalanceListsACurrencyWithBalanceAndNoRate() = runTest {
        val store = store()
        raw(store, d(2031, 5, 2), "GBP", 5_000, 6_000)
        raw(store, d(2031, 5, 3), "JPY", 0, 0)
        val total = repo.observeTotalBalance().first()
        assertEquals(setOf("GBP"), total.missing)
        assertEquals(0L, total.cents)
    }

    @Test
    fun trendsReadRatesOnlyWhenARowIsInAnotherCurrency() = runTest {
        val store = store()
        main(store, d(2031, 5, 5), 1_000)
        val monthly = repo.observeMonthlyLedger(2031, store).first()
        assertEquals(1_000L, monthly[4].endBalanceCents)
        assertEquals(1_000L, repo.observeTotalBalance().first().cents)
    }

    @Test
    fun aValueThatRoundsToZeroIsValidAndZeroNativeIsNot() = runTest {
        val store = store()
        rate("EUR", d(2031, 3, 1), 0.9)
        rate("VND", d(2031, 3, 1), 25_000.0)
        // 100 dong is less than half a cent of euro: the row keeps 0 in the main currency.
        val id = repo.addExpense(
            ExpenseEntity(
                date = d(2031, 3, 5), amountCents = 0, description = "synthetic", categoryId = null, store = store,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                currency = "VND", nativeCents = 100,
            ),
        )
        assertEquals(0L, db.expenseDao().getById(id)!!.amountCents)
        refused {
            repo.addExpense(
                ExpenseEntity(
                    date = d(2031, 3, 5), amountCents = 0, description = "synthetic", categoryId = null, store = store,
                    method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                    currency = "VND", nativeCents = 0, rateState = RateState.MANUAL,
                ),
            )
        }
    }
}
