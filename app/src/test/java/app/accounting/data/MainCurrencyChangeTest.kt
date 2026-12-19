package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.backup.BackupData
import app.accounting.importer.ImportedExpense
import app.accounting.market.DayRate
import app.accounting.model.CryptoTransfer
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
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

/**
 * Changing the main currency, the workbook import in another main currency. Synthetic data only: the rates are invented
 * and the fake fetch stands in for Yahoo Finance. Rates per USD: EUR 0.9, GBP 0.75, JPY 150, USD 1.
 */
@RunWith(RobolectricTestRunner::class)
class MainCurrencyChangeTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    private val d = { y: Int, m: Int, day: Int -> LocalDate.of(y, m, day) }
    private val today = d(2031, 3, 20)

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

    /** Answers like Yahoo: the closes of [series] between the requested days; null for [failing] codes. */
    private class FakeYahoo(val series: Map<String, Map<LocalDate, Double>>, private val failing: Set<String> = emptySet()) {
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

    private val rates = FakeYahoo(
        mapOf(
            "EUR" to mapOf(d(2031, 3, 1) to 0.9, d(2031, 3, 19) to 0.9),
            "GBP" to mapOf(d(2031, 3, 1) to 0.75, d(2031, 3, 19) to 0.75),
            "JPY" to mapOf(d(2031, 3, 1) to 150.0, d(2031, 3, 19) to 150.0),
        ),
    )

    /** Stores the rates of [rates] as already read, so the change needs no request. */
    private suspend fun seedRates() {
        db.rateDao().upsertAll(rates.series.flatMap { (code, days) -> days.map { (day, perUsd) -> RateEntity(code, day, perUsd) } })
        db.currencyDao().upsertAll(listOf("EUR", "GBP", "JPY").map { CurrencyEntity(it, main = false, ratesThrough = today) })
    }

    private suspend fun categoryId(key: String) = db.categoryDao().findByKey(key)!!.id

    /** A row in [currency] (null = the main currency) with its amount in that currency; the main amount comes from the rate. */
    private suspend fun row(store: Store, on: LocalDate, categoryKey: String, cents: Long, currency: String? = null, rateState: RateState? = null, mainCents: Long = 0) =
        repo.addExpense(
            ExpenseEntity(
                date = on, amountCents = mainCents, description = "synthetic", categoryId = categoryId(categoryKey), store = store,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                currency = currency, nativeCents = if (currency == null) null else cents, rateState = rateState,
            ),
        )

    private class Built(val s: Store, val s2: Store, val g: Store, val j: Store)

    /**
     * The same ledger in every test: expenses in euro, dollars, pounds (one typed by hand), a transfer from euro to
     * dollars, dollars to dollars, pounds to yen, two trades (one in pounds with its movement), crypto cash and transfers,
     * a budget, a price and account lists.
     */
    private suspend fun build(): Built {
        seedRates()
        repo.ensureDefaultCategories()
        val s = repo.addAccount("Dollars")
        val s2 = repo.addAccount("Dollars two")
        val g = repo.addAccount("Pounds")
        val j = repo.addAccount("Yen")
        repo.setAccountCurrencies(s, listOf("USD"))
        repo.setAccountCurrencies(g, listOf("GBP"))

        repo.addExpense(
            ExpenseEntity(
                date = d(2031, 3, 5), amountCents = 10_000, description = "synthetic", categoryId = categoryId("GROCERIES"), store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
            ),
        )
        repo.addExpense(
            ExpenseEntity(
                date = d(2031, 3, 6), amountCents = 200_000, description = "synthetic", categoryId = categoryId("SALARY"), store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.INCOME,
            ),
        )
        row(Store.BANK, d(2031, 3, 7), "CLOTHING", 5_000, currency = "USD")
        row(Store.CASH, d(2031, 3, 8), "CLOTHING", 2_000, currency = "GBP")
        row(Store.CASH, d(2031, 3, 9), "GROCERIES", 3_000, currency = "GBP", rateState = RateState.MANUAL, mainCents = 3_500)
        repo.addAccountTransfer(AccountTransfer(d(2031, 3, 10), 10_000, "to dollars", from = Store.BANK, to = s, received = ForeignAmount("USD", 11_000)))
        repo.addAccountTransfer(
            AccountTransfer(d(2031, 3, 11), 0, "dollars to dollars two", from = s, to = s2, sent = ForeignAmount("USD", 2_000), received = ForeignAmount("USD", 2_000)),
        )
        repo.addAccountTransfer(
            AccountTransfer(d(2031, 3, 12), 0, "pounds to yen", from = g, to = j, sent = ForeignAmount("GBP", 1_000), received = ForeignAmount("JPY", 150_000)),
        )
        repo.addTrade(d(2031, 3, 13), "SYNTH", TradeSide.BUY, 2.0, 20_000, "", store = Store.BANK)
        repo.addTrade(d(2031, 3, 13), "SYNTH2", TradeSide.BUY, 1.0, 3_600, "", store = Store.CASH, foreign = ForeignAmount("GBP", 3_000))
        repo.addCryptoTrade(d(2031, 3, 14), "COIN", TradeSide.BUY, 1.0, 5_000, "")
        repo.addCryptoTrade(d(2031, 3, 14), "COIN2", TradeSide.SELL, 0.5, 0, "", foreign = ForeignAmount("GBP", 1_000))
        repo.addCryptoTransfer(d(2031, 3, 15), 8_000, "deposit", Store.BANK)
        repo.addCryptoTransfer(d(2031, 3, 15), 0, "withdrawal", Store.CASH, foreign = ForeignAmount("USD", -4_000))
        repo.setCategoryBudget(categoryId("GROCERIES"), 30_000)
        repo.setPrice("VWCE", 12_345, d(2031, 3, 16))
        return Built(s, s2, g, j)
    }

    /** Totals by hand from the rows: expenses by category and the month of March. */
    private suspend fun categoryTotal(key: String): Long =
        repo.observeTotalsByCategory(d(2031, 3, 1), d(2031, 3, 31)).first().single { it.categoryId == categoryId(key) }.total

    /** Native balance of every account and currency, without the zero entries of listed currencies. */
    private suspend fun nativeBalances(): Map<Store, Map<String, Long>> =
        repo.observeCurrencyBalances().first().mapValues { (_, byCode) -> byCode.filterValues { it != 0L } }.filterValues { it.isNotEmpty() }

    @Test
    fun euroToDollarsAndBackGivesTheFirstAmountsAgain() = runTest {
        build()
        val firstRows = db.expenseDao().getAll()
        val firstGroceries = categoryTotal("GROCERIES")
        val firstClothing = categoryTotal("CLOTHING")

        assertEquals(emptySet<String>(), repo.changeMainCurrency("USD", today, rates.fetch))
        assertEquals("USD", repo.observeMainCurrency().first())
        // Rows in euro: the native amount is kept, the dollar amount converts at 1 / 0.9.
        val groceries = db.expenseDao().getAll().first { it.amountCents == 11_111L }
        assertEquals("EUR", groceries.currency)
        assertEquals(10_000L, groceries.nativeCents)
        assertEquals(RateState.FINAL, groceries.rateState)
        // A row in dollars is in the main currency now: no native amount, its amount is the dollar one.
        val dollarRow = db.expenseDao().getAll().single { it.description == "synthetic" && it.categoryId == categoryId("CLOTHING") && it.currency == null }
        assertEquals(5_000L, dollarRow.amountCents)

        assertEquals(emptySet<String>(), repo.changeMainCurrency("EUR", today, rates.fetch))
        assertEquals("EUR", repo.observeMainCurrency().first())
        assertEquals(firstGroceries, categoryTotal("GROCERIES"))
        assertEquals(firstClothing, categoryTotal("CLOTHING"))
        // Every row but the two legs of the euro-to-dollars transfer, which the pair rule books again: the same rows.
        val afterRows = db.expenseDao().getAll()
        val pairLeg = firstRows.single { it.store == Store.BANK && it.peerId != null && it.amountCents < 0 && it.kind == TxKind.TRANSFER }
        for (before in firstRows.filter { it.id != pairLeg.id && it.id != pairLeg.peerId }) {
            val after = afterRows.single { it.id == before.id }
            if (before.rateState == RateState.MANUAL) {
                // A typed amount converts from its typed value and stays typed: within a cent of the first one.
                assertTrue(before.id.toString(), Math.abs(before.amountCents - after.amountCents) <= 1)
                assertEquals(before.nativeCents, after.nativeCents)
            } else {
                assertEquals(before.id.toString(), before, after)
            }
        }
    }

    @Test
    fun aTransferWithOneSideInTheNewMainCurrencyBooksThatSide() = runTest {
        val built = build()
        repo.changeMainCurrency("USD", today, rates.fetch)

        val euroLeg = db.expenseDao().getAll().single { it.store == Store.BANK && it.kind == TxKind.TRANSFER && it.peerId != null }
        val dollarLeg = db.expenseDao().getById(euroLeg.peerId!!)!!
        assertEquals(built.s, dollarLeg.store)
        // The dollar side is 11,000 dollars: the euro side keeps its 10,000 euro and books -11,000 in dollars, typed.
        assertEquals(-11_000L, euroLeg.amountCents)
        assertEquals(-10_000L, euroLeg.nativeCents)
        assertEquals(RateState.MANUAL, euroLeg.rateState)
        assertEquals(11_000L, dollarLeg.amountCents)
        assertNull(dollarLeg.currency)
    }

    @Test
    fun categoryAndMonthTotalsAreTheSumsByHand() = runTest {
        build()
        val before = repo.observeMonthlyLedger(2031, null).first()[2]
        assertEquals(13_500L, categoryTotal("GROCERIES"))
        assertEquals(6_900L, categoryTotal("CLOTHING"))
        assertEquals(200_000L, before.earnedCents)
        assertEquals(20_400L, before.spentCents)

        repo.changeMainCurrency("USD", today, rates.fetch)

        // Groceries: 11,111 (10,000 EUR) and 3,889 (3,500 EUR typed). Clothing: 5,000 (USD) and 2,667 (2,000 GBP).
        assertEquals(15_000L, categoryTotal("GROCERIES"))
        assertEquals(7_667L, categoryTotal("CLOTHING"))
        val after = repo.observeMonthlyLedger(2031, null).first()[2]
        assertEquals(222_222L, after.earnedCents)
        assertEquals(22_667L, after.spentCents)
    }

    @Test
    fun balancesPerAccountAndCurrencyDoNotMove() = runTest {
        build()
        val before = nativeBalances()

        repo.changeMainCurrency("USD", today, rates.fetch)

        assertEquals(before, nativeBalances())
        // Bank in dollars: +222,222 salary, -11,111 groceries, -5,000 dollars, -11,000 transfer (typed),
        // -22,222 trade and -8,889 crypto deposit. In euro before the change it was 147,500.
        assertEquals(164_000L, repo.observeBalances().first().getValue(Store.BANK))
    }

    @Test
    fun budgetsPricesAccountListsAndTheCryptoRowsMoveWithTheChange() = runTest {
        val built = build()
        repo.changeMainCurrency("USD", today, rates.fetch)

        assertEquals(33_333L, db.categoryDao().findByKey("GROCERIES")!!.budgetCents)
        assertEquals(13_717L, db.priceDao().getAll().single { it.ticker == "VWCE" }.priceCents)

        val lists = repo.observeAccountCurrencies().first()
        assertEquals(listOf("EUR"), lists[Store.BANK])
        assertEquals(listOf("EUR"), lists[Store.CASH])
        assertEquals(listOf("EUR"), lists[built.j])
        assertEquals(listOf("GBP"), lists[built.g])
        // The list of only the new main currency is stored as no rows.
        assertFalse(lists.containsKey(built.s))

        val trades = db.tradeDao().getAll()
        val movement = db.expenseDao().getAll().single { it.description.startsWith("SYNTH2") }
        val synth2 = trades.single { it.ticker == "SYNTH2" }
        assertEquals(4_000L, synth2.amountCents)
        assertEquals(synth2.amountCents, -movement.amountCents)
        assertEquals(22_222L, trades.single { it.ticker == "SYNTH" }.amountCents)

        val crypto = db.cryptoTransferDao().getAll().single { it.amountCents > 0 }
        assertEquals(8_889L, crypto.amountCents)
        assertEquals(RateState.FINAL, crypto.rateState)
        assertEquals(5_556L, db.tradeDao().getAll().single { it.ticker == "COIN" }.amountCents)
        assertEquals(1_333L, db.tradeDao().getAll().single { it.ticker == "COIN2" }.amountCents)
    }

    @Test
    fun aMissingRateChangesNothingAtAll() = runTest {
        build()
        // A row in a currency with no rate on or before its day: the change is refused, nothing else.
        db.expenseDao().insert(
            ExpenseEntity(
                date = d(2031, 3, 5), amountCents = 0, description = "synthetic", categoryId = null, store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                currency = "VND", nativeCents = 1_000, rateState = RateState.PROVISIONAL,
            ),
        )
        val before: BackupData = repo.exportBackup("test", "2031-03-20")
        val vnd = FakeYahoo(mapOf("VND" to mapOf(today to 25_000.0)))

        assertEquals(setOf("VND"), repo.changeMainCurrency("USD", today, vnd.fetch))

        assertEquals("EUR", repo.observeMainCurrency().first())
        assertEquals(before, repo.exportBackup("test", "2031-03-20"))
    }

    @Test
    fun aFailedRequestChangesNothingAtAll() = runTest {
        build()
        val before = repo.exportBackup("test", "2031-03-20")
        val failing = FakeYahoo(rates.series, failing = setOf("GBP"))

        assertEquals(setOf("GBP"), repo.changeMainCurrency("USD", today, failing.fetch))

        assertEquals("EUR", repo.observeMainCurrency().first())
        assertEquals(before, repo.exportBackup("test", "2031-03-20"))
    }

    @Test
    fun withoutRowsBudgetsOrPricesNothingIsRequested() = runTest {
        val fake = FakeYahoo(emptyMap())

        assertEquals(emptySet<String>(), repo.changeMainCurrency("USD", today, fake.fetch))

        assertTrue(fake.requests.isEmpty())
        assertEquals("USD", repo.observeMainCurrency().first())
    }

    @Test
    fun anUnknownCodeIsRefusedAndTheSameCodeDoesNothing() = runTest {
        build()
        val before = repo.exportBackup("test", "2031-03-20")
        try {
            repo.changeMainCurrency("XXX", today, rates.fetch)
            fail("An unknown currency must be refused")
        } catch (e: IllegalArgumentException) {
            // expected
        }
        assertEquals(emptySet<String>(), repo.changeMainCurrency("EUR", today, rates.fetch))
        assertEquals(before, repo.exportBackup("test", "2031-03-20"))
    }

    @Test
    fun aManualRowInAThirdCurrencyKeepsItsTypedValueConvertedFromTheOldMain() = runTest {
        build()
        repo.changeMainCurrency("USD", today, rates.fetch)

        val typed = db.expenseDao().getAll().single { it.currency == "GBP" && it.rateState == RateState.MANUAL }
        assertEquals("GBP", typed.currency)
        assertEquals(3_000L, typed.nativeCents)
        // 3,500 euro typed by hand, at 1 / 0.9 dollars per euro.
        assertEquals(3_889L, typed.amountCents)
    }

    @Test
    fun aTenThousandRowLedgerChangesInSeconds() = runTest {
        seedRates()
        repo.ensureDefaultCategories()
        val groceries = categoryId("GROCERIES")
        // Dates from 2 March: each currency has a rate before them (1 March).
        db.expenseDao().insertAll(
            (0 until 10_000).map { i ->
                val on = d(2031, 3, 2 + i % 17)
                val base = ExpenseEntity(
                    date = on, amountCents = 0, description = "synthetic", categoryId = groceries, store = Store.BANK,
                    method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                )
                when (i % 3) {
                    0 -> base.copy(amountCents = 1_000L + i)
                    1 -> base.copy(store = Store.CASH, currency = "GBP", nativeCents = 500L + i, rateState = RateState.FINAL)
                    else -> base.copy(currency = "JPY", nativeCents = 90_000L + i, rateState = RateState.FINAL)
                }
            },
        )
        val started = System.nanoTime()

        assertEquals(emptySet<String>(), repo.changeMainCurrency("USD", today, rates.fetch))

        val seconds = (System.nanoTime() - started) / 1e9
        println("Main currency change of 10,000 rows: $seconds s")
        assertTrue("took $seconds s", seconds < 10.0)
        assertEquals(10_000, db.expenseDao().getAll().size)
    }

    @Test
    fun importWithDollarsAsMainCurrencyStoresEuroRows() = runTest {
        repo.changeMainCurrency("USD", today, rates.fetch)
        assertEquals(emptySet<String>(), repo.ensureHistory(setOf("EUR"), d(2031, 3, 5), today, rates.fetch))

        repo.replaceImported(
            listOf(
                ImportedExpense(d(2031, 3, 5), 10_000, "Groceries", "GROCERIES", Store.BANK, PaymentMethod.DIRECT, "Sheet!1"),
                ImportedExpense(d(2031, 3, 2), 5_000, "Opening", null, Store.BANK, PaymentMethod.DIRECT, "Sheet!2", kind = TxKind.OPENING),
            ),
            rules = emptyList(),
            cryptoTransfers = listOf(CryptoTransfer(d(2031, 3, 6), 3_000, "Kraken")),
        )

        val groceries = db.expenseDao().getAll().single { it.source == Source.IMPORT && it.kind == TxKind.EXPENSE }
        assertEquals("EUR", groceries.currency)
        assertEquals(10_000L, groceries.nativeCents)
        assertEquals(11_111L, groceries.amountCents)
        assertEquals(RateState.FINAL, groceries.rateState)
        val crypto = db.cryptoTransferDao().getAll().single()
        assertEquals(3_333L, crypto.amountCents)
        assertEquals(3_000L, crypto.nativeCents)
        assertEquals(listOf("EUR"), repo.observeAccountCurrencies().first()[Store.BANK])
    }

    @Test
    fun anImportWithAMissingRateThrowsBeforeAnythingIsDeleted() = runTest {
        repo.changeMainCurrency("USD", today, rates.fetch)
        repo.ensureHistory(setOf("EUR"), d(2031, 3, 5), today, rates.fetch)
        repo.replaceImported(
            listOf(ImportedExpense(d(2031, 3, 5), 10_000, "Groceries", "GROCERIES", Store.BANK, PaymentMethod.DIRECT, "Sheet!1")),
            rules = emptyList(),
        )
        val before = repo.exportBackup("test", "2031-03-20")

        try {
            repo.replaceImported(
                listOf(ImportedExpense(d(2029, 1, 2), 500, "Too early", "GROCERIES", Store.BANK, PaymentMethod.DIRECT, "Sheet!9")),
                rules = emptyList(),
            )
            fail("A row before every stored rate must be refused")
        } catch (e: IllegalArgumentException) {
            // expected
        }
        assertEquals(before, repo.exportBackup("test", "2031-03-20"))
    }

    @Test
    fun exchangeCashIsKeptPerCurrencyAndTotalledAtTheNewestRates() = runTest {
        seedRates()
        repo.addCryptoTransfer(d(2031, 3, 15), 0, "deposit in pounds", Store.BANK, foreign = ForeignAmount("GBP", 1_000))
        repo.addCryptoTrade(d(2031, 3, 16), "COIN", TradeSide.BUY, 1.0, 0, "", foreign = ForeignAmount("USD", 500))

        val cash = repo.observeExchangeCash().first()

        assertEquals(setOf("GBP", "USD"), cash.byCurrency.keys)
        assertEquals(1_000L, cash.byCurrency.getValue("GBP").cashCents)
        assertEquals(-500L, cash.byCurrency.getValue("USD").cashCents)
        // 1,000 GBP at 0.9 / 0.75 euro, and minus 500 USD at 0.9 euro.
        assertEquals(1_200L - 450L, cash.totalCents)
        assertTrue(cash.missing.isEmpty())
    }

    @Test
    fun aMainCurrencyRowOfZeroStaysZeroInEveryCurrency() = runTest {
        seedRates()
        repo.ensureDefaultCategories()
        // A row of 0 in the main currency has no native amount to keep: it stays a main-currency row.
        repo.addExpense(
            ExpenseEntity(
                date = d(2031, 3, 5), amountCents = 0, description = "synthetic", categoryId = categoryId("SALARY"), store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.INCOME,
            ),
        )

        assertEquals(emptySet<String>(), repo.changeMainCurrency("USD", today, rates.fetch))
        val inDollars = db.expenseDao().getAll().single()
        assertNull(inDollars.currency)
        assertEquals(0L, inDollars.amountCents)

        assertEquals(emptySet<String>(), repo.changeMainCurrency("EUR", today, rates.fetch))
        val back = db.expenseDao().getAll().single()
        assertNull(back.currency)
        assertEquals(0L, back.amountCents)
    }

    @Test
    fun importedTradesInEuroUnderAnotherMainCurrency() = runTest {
        repo.changeMainCurrency("USD", today, rates.fetch)
        repo.ensureHistory(setOf("EUR"), d(2031, 3, 5), today, rates.fetch)

        repo.replaceImportedTrades(listOf(Trade(d(2031, 3, 6), "IMP", TradeSide.BUY, 1.0, 9_000, "Workbook")))

        val trade = db.tradeDao().getAll().single()
        assertEquals("EUR", trade.currency)
        assertEquals(9_000L, trade.nativeCents)
        assertEquals(10_000L, trade.amountCents)
        assertEquals(RateState.FINAL, trade.rateState)
    }
}
