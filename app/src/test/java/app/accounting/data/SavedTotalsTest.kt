package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Saved (earned minus spent) per period, from the monthly and yearly ledgers. Synthetic amounts only. */
@RunWith(RobolectricTestRunner::class)
class SavedTotalsTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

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
    fun savedIsEarnedMinusSpent() {
        assertEquals(65_000L, PeriodTotals(5, 100_000, 35_000, 0).savedCents())
        assertEquals(-20_000L, PeriodTotals(6, 0, 20_000, 0).savedCents())
    }

    @Test
    fun savedPerAccountAndAllIgnoreTransfersAndOpenings() = runTest {
        repo.ensureDefaultCategories()
        val salary = db.categoryDao().findByKey("SALARY")!!.id
        val home = db.categoryDao().findByKey("HOME")!!.id
        // May 2034: income 1000.00, expenses 400.00 and a 50.00 refund, a 300.00 transfer from bank to cash.
        row("2034-01-01", 500_000, TxKind.OPENING, Store.BANK, null)
        row("2034-05-02", 100_000, TxKind.INCOME, Store.BANK, salary)
        row("2034-05-10", 40_000, TxKind.EXPENSE, Store.BANK, home)
        row("2034-05-11", -5_000, TxKind.EXPENSE, Store.BANK, home)
        row("2034-05-12", -30_000, TxKind.TRANSFER, Store.BANK, null)
        row("2034-05-12", 30_000, TxKind.TRANSFER, Store.CASH, null)
        // June 2034: spending higher than income.
        row("2034-06-03", 20_000, TxKind.EXPENSE, Store.BANK, home)

        val all = repo.observeMonthlyLedger(2034, null).first()
        assertEquals(65_000L, all[4].savedCents())
        assertEquals(-20_000L, all[5].savedCents())
        assertEquals(0L, all[0].savedCents())
        // Balance of All: opening + income - net spending; the transfer nets to zero.
        assertEquals(565_000L, all[4].endBalanceCents)

        assertEquals(65_000L, repo.observeMonthlyLedger(2034, Store.BANK).first()[4].savedCents())
        assertEquals(0L, repo.observeMonthlyLedger(2034, Store.CASH).first()[4].savedCents())
        assertEquals(30_000L, repo.observeMonthlyLedger(2034, Store.CASH).first()[4].endBalanceCents)
        assertEquals(0L, repo.observeMonthlyLedger(2034, Store.POSTAL).first()[4].savedCents())

        // Yearly: the months sum.
        val year = repo.observeYearlyLedger(null).first().single()
        assertEquals(2034, year.period)
        assertEquals(45_000L, year.savedCents())
    }

    private suspend fun row(date: String, cents: Long, kind: TxKind, store: Store, categoryId: Long?) {
        db.expenseDao().insert(
            ExpenseEntity(
                date = LocalDate.parse(date),
                amountCents = cents,
                description = "synthetic",
                categoryId = categoryId,
                store = store,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
                kind = kind,
            ),
        )
    }
}
