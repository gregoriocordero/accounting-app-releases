package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.importer.CashewRow
import app.accounting.importer.ImportedExpense
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/**
 * Cashew rows in currencies other than the main one. Synthetic data only: the rates are invented. Rates per USD:
 * EUR 0.9, JPY 150; USD has none. The main currency is euro.
 */
@RunWith(RobolectricTestRunner::class)
class CashewCurrencyImportTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository
    private val day = LocalDate.of(2032, 1, 5)
    private val today = LocalDate.of(2032, 1, 20)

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

    /** The rates as already read, so the import needs no request. */
    private suspend fun seedEuroAndYen() {
        db.rateDao().upsertAll(listOf(RateEntity("EUR", day.minusDays(1), 0.9), RateEntity("JPY", day.minusDays(1), 150.0)))
        db.currencyDao().upsertAll(listOf("EUR", "JPY").map { CurrencyEntity(it, main = false, ratesThrough = today) })
    }

    private fun cashew(currency: String, cents: Long, account: String, row: Int, kind: TxKind = TxKind.EXPENSE) =
        CashewRow(day, cents, kind, "synthetic $row", account, "Food", row, currency)

    private suspend fun storeNamed(name: String): Store = repo.observeAccounts().first().single { it.name == name }.store

    private suspend fun cashewRows() = db.expenseDao().getAll().filter { it.source == Source.CASHEW }.sortedBy { it.sourceRef }

    @Test
    fun dollarAndYenRowsKeepTheirOwnAmountAndTakeTheEuroAmountFromTheRate() = runTest {
        seedEuroAndYen()
        val rows = listOf(
            cashew("EUR", 1250, "Main Account", 2),
            cashew("USD", 1000, "Dollar Account", 3),
            cashew("JPY", 15000, "Main Account", 4),
        )
        repo.replaceCashew(rows, mapOf("Main Account" to null, "Dollar Account" to null))

        val byRef = cashewRows().associateBy { it.sourceRef }
        // Euro row: no currency. Dollars: 10.00 USD is 9.00 EUR (0.9 per USD). Yen: 150.00 JPY is 0.90 EUR.
        assertEquals(null, byRef.getValue("Cashew!2").currency)
        assertEquals(1250L, byRef.getValue("Cashew!2").amountCents)
        with(byRef.getValue("Cashew!3")) {
            assertEquals("USD", currency)
            assertEquals(1000L, nativeCents)
            assertEquals(900L, amountCents)
            assertEquals(RateState.FINAL, rateState)
        }
        with(byRef.getValue("Cashew!4")) {
            assertEquals("JPY", currency)
            assertEquals(15000L, nativeCents)
            assertEquals(90L, amountCents)
        }
        // The balance of each account is in euro.
        val balances = repo.observeBalances().first()
        assertEquals(-900L, balances.getValue(storeNamed("Dollar Account")))
        assertEquals(-1250L - 90L, balances.getValue(storeNamed("Main Account")))
    }

    @Test
    fun aNewAccountWithDollarsOnlyGetsDollarsInItsList() = runTest {
        seedEuroAndYen()
        repo.replaceCashew(listOf(cashew("USD", 1000, "Dollar Account", 2)), mapOf("Dollar Account" to null))
        assertEquals(listOf("USD"), repo.observeAccountCurrencies().first()[storeNamed("Dollar Account")])
    }

    @Test
    fun aNewAccountWithEuroAndDollarsGetsEuroAndDollars() = runTest {
        seedEuroAndYen()
        repo.replaceCashew(
            listOf(cashew("EUR", 1250, "Mixed Account", 2), cashew("USD", 1000, "Mixed Account", 3)),
            mapOf("Mixed Account" to null),
        )
        assertEquals(listOf("EUR", "USD"), repo.observeAccountCurrencies().first()[storeNamed("Mixed Account")])
    }

    @Test
    fun anExistingDollarAccountGetsAEuroRowAfterDollars() = runTest {
        seedEuroAndYen()
        repo.addAccount("Dollar Account")
        val store = storeNamed("Dollar Account")
        repo.setAccountCurrencies(store, listOf("USD"))
        repo.replaceCashew(listOf(cashew("EUR", 1250, "Dollar Account", 2)), mapOf("Dollar Account" to store))
        assertEquals(listOf("USD", "EUR"), repo.observeAccountCurrencies().first()[store])
    }

    @Test
    fun aWorkbookOnlyAccountWithDollarsAsMainGetsEuroOnly() = runTest {
        seedEuroAndYen()
        db.currencyDao().upsertAll(listOf(CurrencyEntity("USD", main = true, ratesThrough = null)))
        repo.replaceImported(
            listOf(ImportedExpense(day, 1000, "synthetic", "Food", Store("Workbook Only"), PaymentMethod.DIRECT, "Sheet!2")),
            rules = emptyList(),
        )
        assertEquals(listOf("EUR"), repo.observeAccountCurrencies().first()[Store("Workbook Only")])
    }

    @Test
    fun anAccountWithTwoCurrenciesListsThemOnceAndAReimportReplacesTheRows() = runTest {
        seedEuroAndYen()
        val accounts = mapOf("Main Account" to null)
        val rows = listOf(cashew("EUR", 1250, "Main Account", 2), cashew("USD", 1000, "Main Account", 3), cashew("JPY", 15000, "Main Account", 4))
        repo.replaceCashew(rows, accounts)
        repo.replaceCashew(rows, accounts)
        assertEquals(3, cashewRows().size)
        val store = storeNamed("Main Account")
        assertEquals(listOf("EUR", "USD", "JPY"), repo.observeAccountCurrencies().first()[store])

        // The dollar rows are gone from the file; the list keeps the currency the account already had.
        repo.replaceCashew(listOf(cashew("EUR", 1250, "Main Account", 2)), accounts)
        assertEquals(1, cashewRows().size)
        assertEquals(listOf("EUR", "USD", "JPY"), repo.observeAccountCurrencies().first()[store])
    }

    @Test
    fun aMissingRateThrowsAndChangesNothing() = runTest {
        seedEuroAndYen()
        repo.replaceCashew(listOf(cashew("USD", 1000, "Dollar Account", 2)), mapOf("Dollar Account" to null))
        val before = repo.exportBackup("test", "2032-01-20")
        val rowsBefore = cashewRows()

        // No yen rate is stored for a day before the first one: the yen row cannot be converted.
        val yenOnly = cashew("JPY", 15000, "Other Account", 9).copy(date = LocalDate.of(2031, 6, 1))
        try {
            repo.replaceCashew(listOf(cashew("EUR", 500, "Dollar Account", 5), yenOnly), mapOf("Dollar Account" to null, "Other Account" to null))
            fail("A row with no rate must be refused")
        } catch (e: IllegalArgumentException) {
            assertEquals(true, e.message!!.contains("JPY"))
        }
        assertEquals(rowsBefore, cashewRows())
        assertEquals(before, repo.exportBackup("test", "2032-01-20"))
    }
}
