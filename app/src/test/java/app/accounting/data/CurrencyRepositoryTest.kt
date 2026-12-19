package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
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

/** Synthetic data only: amounts and rates are invented. Rates are per USD, as the app stores them. */
@RunWith(RobolectricTestRunner::class)
class CurrencyRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    private val fri = LocalDate.of(2031, 1, 10)
    private val sat = LocalDate.of(2031, 1, 11)
    private val mon = LocalDate.of(2031, 1, 13)
    private val tue = LocalDate.of(2031, 1, 14)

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

    private suspend fun currencyRow(code: String, date: LocalDate?, main: Boolean = false) =
        db.currencyDao().upsertAll(listOf(CurrencyEntity(code, main, date)))

    private fun row(
        store: Store,
        cents: Long,
        on: LocalDate = fri,
        currency: String? = null,
        native: Long? = null,
        state: RateState? = null,
        kind: TxKind = TxKind.TRANSFER,
    ) = ExpenseEntity(
        date = on, amountCents = cents, description = "synthetic", categoryId = null, store = store,
        method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = kind,
        currency = currency, nativeCents = native, rateState = state,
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

    private suspend fun newAccount(name: String = "Synthetic"): Store = repo.addAccount(name)

    @Test
    fun mainCurrencyIsEuroUntilARowSaysOtherwise() = runTest {
        assertEquals("EUR", repo.observeMainCurrency().first())
        currencyRow("USD", null, main = true)
        assertEquals("USD", repo.observeMainCurrency().first())
    }

    @Test
    fun twoCurrenciesInOneAccountKeepSeparateBalances() = runTest {
        rate("EUR", LocalDate.of(2031, 1, 1), 0.9)
        val store = newAccount()
        repo.setAccountCurrencies(store, listOf("USD", "EUR"))
        repo.addExpense(row(store, 0, currency = "USD", native = 10_000))
        repo.addExpense(row(store, -2_000))

        assertEquals(mapOf(store to mapOf("USD" to 10_000L, "EUR" to -2_000L)), repo.observeCurrencyBalances().first())
        assertEquals(7_000L, repo.observeBalances().first()[store])
        assertEquals(mapOf(store to listOf("USD", "EUR")), repo.observeAccountCurrencies().first())
    }

    @Test
    fun aListedCurrencyWithoutEntriesShowsZero() = runTest {
        val store = newAccount()
        repo.setAccountCurrencies(store, listOf("EUR", "GBP"))
        assertEquals(mapOf(store to mapOf("EUR" to 0L, "GBP" to 0L)), repo.observeCurrencyBalances().first())
    }

    @Test
    fun aCurrencyWithEntriesStaysListedWhenItsSumIsZero() = runTest {
        val store = newAccount()
        repo.setAccountCurrencies(store, listOf("EUR", "USD"))
        db.expenseDao().insert(row(store, 4600L, currency = "USD", native = 5000L))
        db.expenseDao().insert(row(store, -4600L, currency = "USD", native = -5000L))
        // The dollars sum to zero: the balance does not show them, the entries still do (the account stays locked).
        assertEquals(0L, repo.observeCurrencyBalances().first()[store]?.get("USD"))
        assertEquals(mapOf(store to setOf("USD")), repo.observeEntryCurrencies().first())
    }

    @Test
    fun setAccountCurrenciesValidatesAndRefusesDroppingAUsedCurrency() = runTest {
        rate("EUR", LocalDate.of(2031, 1, 1), 0.9)
        val store = newAccount()
        refused { repo.setAccountCurrencies(store, emptyList()) }
        refused { repo.setAccountCurrencies(store, listOf("USD", "USD")) }
        refused { repo.setAccountCurrencies(store, listOf("usd")) }
        refused { repo.setAccountCurrencies(store, listOf("US")) }

        repo.setAccountCurrencies(store, listOf("USD", "EUR"))
        repo.addExpense(row(store, 0, currency = "USD", native = 500))
        refused { repo.setAccountCurrencies(store, listOf("EUR")) }
        repo.setAccountCurrencies(store, listOf("EUR", "USD"))
        assertEquals(listOf("EUR", "USD"), repo.observeAccountCurrencies().first()[store])
    }

    @Test
    fun theMainCurrencyAloneStoresNoRows() = runTest {
        val store = newAccount()
        repo.setAccountCurrencies(store, listOf("USD"))
        repo.setAccountCurrencies(store, listOf("EUR"))
        assertTrue(db.accountCurrencyDao().getAll().isEmpty())
        assertTrue(repo.observeAccountCurrencies().first().isEmpty())
    }

    @Test
    fun rateIsTheCloseBeforeTheEntryAndSkipsTheWeekend() = runTest {
        rate("EUR", fri, 0.90)
        rate("EUR", mon, 0.95)
        assertEquals(9_000L, repo.convert("USD", 10_000, sat)?.amountCents)
        assertEquals(9_000L, repo.convert("USD", 10_000, mon)?.amountCents)
        assertEquals(9_500L, repo.convert("USD", 10_000, tue)?.amountCents)
    }

    @Test
    fun noRateBeforeTheDateIsNull() = runTest {
        rate("EUR", fri, 0.90)
        assertNull(repo.convert("USD", 10_000, fri))
        assertNull(repo.convert("USD", 10_000, LocalDate.of(2031, 1, 1)))
        val store = newAccount()
        refused { repo.addExpense(row(store, 0, on = fri, currency = "USD", native = 10_000)) }
    }

    @Test
    fun finalUpToRatesThroughAndProvisionalAfter() = runTest {
        rate("EUR", LocalDate.of(2031, 1, 19), 0.90)
        currencyRow("EUR", LocalDate.of(2031, 1, 20))
        val onBorder = repo.convert("USD", 10_000, LocalDate.of(2031, 1, 20))
        val dayAfter = repo.convert("USD", 10_000, LocalDate.of(2031, 1, 21))
        assertEquals(RateState.FINAL, onBorder?.state)
        assertEquals(RateState.PROVISIONAL, dayAfter?.state)
        assertEquals(9_000L, onBorder?.amountCents)
        assertEquals(9_000L, dayAfter?.amountCents)
    }

    @Test
    fun provisionalRowsAreConvertedAgainAfterNewRatesButFinalAndManualRowsAreNot() = runTest {
        rate("EUR", fri, 0.90)
        rate("EUR", LocalDate.of(2031, 1, 19), 0.90)
        currencyRow("EUR", LocalDate.of(2031, 1, 20))
        val store = newAccount()
        val day = LocalDate.of(2031, 1, 21)
        repo.addExpense(row(store, 0, on = day, currency = "USD", native = 10_000))
        val manual = db.expenseDao().insert(row(store, 1_234, on = day, currency = "USD", native = 10_000, state = RateState.MANUAL))
        // A FINAL row written past the repository: its amount must survive the recompute.
        val final = db.expenseDao().insert(row(store, 7_777, on = LocalDate.of(2031, 1, 19), currency = "USD", native = 10_000, state = RateState.FINAL))
        val provisional = db.expenseDao().getAll().single { it.rateState == RateState.PROVISIONAL }
        assertEquals(9_000L, provisional.amountCents)

        rate("EUR", LocalDate.of(2031, 1, 20), 0.80)
        currencyRow("EUR", LocalDate.of(2031, 1, 22))
        repo.recomputeProvisional()

        val rows = db.expenseDao().getAll()
        assertEquals(8_000L, rows.single { it.id == provisional.id }.amountCents)
        assertEquals(RateState.FINAL, rows.single { it.id == provisional.id }.rateState)
        assertEquals(1_234L, rows.single { it.id == manual }.amountCents)
        assertEquals(7_777L, rows.single { it.id == final }.amountCents)
    }

    @Test
    fun eurMainWithUsdAndJpyRows() = runTest {
        rate("EUR", LocalDate.of(2031, 1, 1), 0.9)
        rate("JPY", LocalDate.of(2031, 1, 1), 150.0)
        // 1,000 yen stored in hundredths: 100,000 cents.
        assertEquals(600L, repo.convert("JPY", 100_000, fri)?.amountCents)
        assertEquals(9_000L, repo.convert("USD", 10_000, fri)?.amountCents)
        assertEquals(0.9, repo.latestRate("USD")!!, 1e-12)
        assertEquals(0.9 / 150.0, repo.latestRate("JPY")!!, 1e-12)
        assertEquals(1.0, repo.latestRate("EUR")!!, 0.0)
    }

    @Test
    fun usdMainWithEurRows() = runTest {
        currencyRow("USD", null, main = true)
        rate("EUR", LocalDate.of(2031, 1, 1), 0.9)
        currencyRow("EUR", LocalDate.of(2031, 1, 10))
        val converted = repo.convert("EUR", 10_000, fri)
        assertEquals(11_111L, converted?.amountCents)
        assertEquals(RateState.FINAL, converted?.state)
        assertNull(repo.convert("EUR", 10_000, LocalDate.of(2031, 1, 1)))
        assertEquals(10_000L, repo.convert("USD", 10_000, fri)?.amountCents)
        assertNull(repo.convert("USD", 10_000, fri)?.state)
    }

    @Test
    fun roundingIsHalfUpAndKeepsTheSign() = runTest {
        rate("EUR", LocalDate.of(2031, 1, 1), 0.1)
        assertEquals(1L, repo.convert("USD", 5, fri)?.amountCents)
        assertEquals(-1L, repo.convert("USD", -5, fri)?.amountCents)
        assertEquals(2L, repo.convert("USD", 15, fri)?.amountCents)
        assertEquals(-2L, repo.convert("USD", -15, fri)?.amountCents)
        assertEquals(3L, repo.convert("USD", 25, fri)?.amountCents)
    }

    @Test
    fun transferInsideOneAccountBetweenTwoCurrencies() = runTest {
        rate("EUR", LocalDate.of(2031, 1, 1), 0.9)
        rate("GBP", LocalDate.of(2031, 1, 1), 0.8)
        val store = newAccount()
        repo.setAccountCurrencies(store, listOf("USD", "GBP"))
        repo.addExpense(row(store, 0, currency = "USD", native = 10_000))
        repo.addAccountTransfer(
            AccountTransfer(
                date = fri, amountCents = 0, description = "synthetic exchange", from = store, to = store,
                sent = ForeignAmount("USD", 4_000), received = ForeignAmount("GBP", 3_000),
            ),
        )
        assertEquals(mapOf(store to mapOf("USD" to 6_000L, "GBP" to 3_000L)), repo.observeCurrencyBalances().first())
        val out = db.expenseDao().getAll().single { it.currency == "USD" && it.nativeCents == -4_000L }
        val into = db.expenseDao().getAll().single { it.currency == "GBP" }
        assertEquals(-3_600L, out.amountCents)
        assertEquals(3_375L, into.amountCents)
        assertEquals(out.id, into.peerId)
        val transfer = repo.getAccountTransfer(out.id)
        assertEquals(ForeignAmount("USD", 4_000), transfer?.sent)
        assertEquals(ForeignAmount("GBP", 3_000), transfer?.received)

        refused {
            repo.addAccountTransfer(AccountTransfer(fri, 100, "synthetic", from = store, to = store))
        }
    }

    @Test
    fun closeRefusedWhileAnyCurrencyHasABalance() = runTest {
        rate("EUR", LocalDate.of(2031, 1, 1), 0.9)
        val store = newAccount()
        repo.setAccountCurrencies(store, listOf("USD", "EUR"))
        repo.addExpense(row(store, 0, currency = "USD", native = 10_000))
        repo.addExpense(row(store, -9_000))
        // The main-currency balance is zero, but the USD balance is not.
        refused { repo.closeAccount(store) }
        repo.addExpense(row(store, 0, currency = "USD", native = -10_000))
        // Every currency is zero now only once the main-currency row is cancelled too.
        refused { repo.closeAccount(store) }
        repo.addExpense(row(store, 9_000))
        repo.closeAccount(store)
        assertTrue(repo.observeAccounts().first().single { it.store == store }.closed)
    }

    @Test
    fun deleteAccountRemovesItsCurrencies() = runTest {
        val store = newAccount()
        repo.setAccountCurrencies(store, listOf("USD", "EUR"))
        repo.deleteAccount(store)
        assertTrue(db.accountCurrencyDao().getAll().isEmpty())
    }

    @Test
    fun openingBalancePerCurrency() = runTest {
        val store = newAccount()
        val day = LocalDate.of(2031, 1, 5)
        // No rate stored: the USD opening needs its main-currency amount.
        refused { repo.setOpeningBalance(store, 5_000, day, currency = "USD") }
        repo.setOpeningBalance(store, 5_000, day, currency = "USD", mainCents = 4_600)
        repo.setOpeningBalance(store, 300, day)
        assertEquals(mapOf("EUR" to (300L to day), "USD" to (5_000L to day)), repo.observeManualOpenings().first()[store])
        assertEquals(mapOf("EUR" to 300L, "USD" to 5_000L), repo.observeCurrencyBalances().first()[store])

        repo.setOpeningBalance(store, 0, day, currency = "USD")
        assertEquals(mapOf("EUR" to (300L to day)), repo.observeManualOpenings().first()[store])
    }

    @Test
    fun invariantRefusesBadMoneyFields() = runTest {
        rate("EUR", LocalDate.of(2031, 1, 1), 0.9)
        val store = newAccount()
        refused { repo.addExpense(row(store, 100, currency = "EUR", native = 100, state = RateState.MANUAL)) }
        refused { repo.addExpense(row(store, -100, currency = "USD", native = 100, state = RateState.MANUAL)) }
        refused { repo.addExpense(row(store, 100, currency = "USD", native = null, state = RateState.MANUAL)) }
        refused { repo.addExpense(row(store, 100, currency = "usd", native = 100, state = RateState.MANUAL)) }
        refused { repo.addExpense(row(store, 100, currency = "GBP", native = 100, state = null)) }
    }

    @Test
    fun tradeAndItsMovementStayConsistentAfterRecompute() = runTest {
        rate("EUR", LocalDate.of(2031, 1, 19), 0.90)
        currencyRow("EUR", LocalDate.of(2031, 1, 20))
        val store = newAccount()
        val day = LocalDate.of(2031, 1, 21)
        val tradeId = repo.addTrade(day, "SYNTH", TradeSide.BUY, 2.0, 0, "", store, ForeignAmount("USD", 10_001))
        val before = repo.getTrade(tradeId)!!
        assertEquals(9_001L, before.amountCents)
        assertEquals(RateState.PROVISIONAL, before.rateState)

        rate("EUR", LocalDate.of(2031, 1, 20), 0.80)
        currencyRow("EUR", LocalDate.of(2031, 1, 22))
        repo.recomputeProvisional()

        val after = repo.getTrade(tradeId)!!
        val movement = db.expenseDao().getById(after.movementId!!)!!
        assertEquals(8_001L, after.amountCents)
        assertEquals(-8_001L, movement.amountCents)
        assertEquals(RateState.FINAL, after.rateState)
        assertEquals(RateState.FINAL, movement.rateState)
        assertEquals(-10_001L, movement.nativeCents)
    }

    @Test
    fun cryptoTransferAndItsMovementUseTheSameAmount() = runTest {
        rate("EUR", fri, 0.9)
        val store = newAccount()
        val id = repo.addCryptoTransfer(mon, 10_001, "synthetic", store, ForeignAmount("USD", 10_001))
        val transfer = repo.getCryptoTransfer(id)!!
        val movement = db.expenseDao().getById(transfer.movementId!!)!!
        assertEquals(9_001L, transfer.amountCents)
        assertEquals(-9_001L, movement.amountCents)
        assertEquals(-10_001L, movement.nativeCents)
    }
}
