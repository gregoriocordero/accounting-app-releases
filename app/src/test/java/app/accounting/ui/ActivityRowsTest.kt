package app.accounting.ui

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class ActivityRowsTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = AccountingRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun row(date: LocalDate, cents: Long, kind: TxKind, categoryId: Long?, method: PaymentMethod = PaymentMethod.DIRECT) =
        ExpenseEntity(
            date = date,
            amountCents = cents,
            description = "Synthetic $kind",
            categoryId = categoryId,
            store = Store.BANK,
            method = method,
            source = Source.MANUAL,
            sourceRef = null,
            kind = kind,
        )

    @Test
    fun monthRowsHaveEveryKindOfTheMonthNewestFirst() = runBlocking {
        repo.ensureDefaultCategories()
        val groceries = db.categoryDao().findByKey("GROCERIES")!!.id
        val salary = db.categoryDao().findByKey("SALARY")!!.id
        val june = LocalDate.of(2030, 6, 1)
        db.expenseDao().insert(row(june.withDayOfMonth(2), 1250, TxKind.EXPENSE, groceries))
        db.expenseDao().insert(row(june.withDayOfMonth(20), 300, TxKind.EXPENSE, groceries))
        db.expenseDao().insert(row(june.withDayOfMonth(10), 120000, TxKind.INCOME, salary))
        db.expenseDao().insert(row(june.withDayOfMonth(15), -5000, TxKind.TRANSFER, null))
        db.expenseDao().insert(row(june.withDayOfMonth(1), 100000, TxKind.OPENING, null))
        db.expenseDao().insert(row(LocalDate.of(2030, 7, 1), 999, TxKind.EXPENSE, groceries))

        val rows = repo.observeMonthRows(2030, 6).first()

        assertEquals(5, rows.size)
        assertEquals(listOf(20, 15, 10, 2, 1), rows.map { it.date.dayOfMonth })
        assertEquals(setOf(TxKind.EXPENSE, TxKind.INCOME, TxKind.TRANSFER, TxKind.OPENING), rows.map { it.kind }.toSet())
    }

    @Test
    fun filtersSplitKinds() {
        assertTrue(ActivityFilter.ALL.matches(TxKind.OPENING))
        assertTrue(ActivityFilter.SPENT.matches(TxKind.EXPENSE))
        assertFalse(ActivityFilter.SPENT.matches(TxKind.INCOME))
        assertTrue(ActivityFilter.EARNED.matches(TxKind.INCOME))
        assertTrue(ActivityFilter.MOVES.matches(TxKind.TRANSFER))
        assertTrue(ActivityFilter.MOVES.matches(TxKind.OPENING))
        assertFalse(ActivityFilter.MOVES.matches(TxKind.EXPENSE))
    }

    @Test
    fun signedAmountTextFollowsMoneyDirection() {
        val spent = row(LocalDate.of(2030, 1, 1), 1250, TxKind.EXPENSE, null)
        assertEquals("−" + formatCents(1250), signedAmountText(spent))
        assertEquals("+" + formatCents(300), signedAmountText(spent.copy(amountCents = -300)))
        assertEquals("+" + formatCents(120000), signedAmountText(spent.copy(amountCents = 120000, kind = TxKind.INCOME)))
        assertEquals("−" + formatCents(5000), signedAmountText(spent.copy(amountCents = -5000, kind = TxKind.TRANSFER)))
        assertEquals("+" + formatCents(5000), signedAmountText(spent.copy(amountCents = 5000, kind = TxKind.OPENING)))
    }

    @Test
    fun signedTotalOfTheListedRows() {
        val date = LocalDate.of(2030, 1, 1)
        // Spending 120.00 and a refund of 20.00: the total is spending minus refunds.
        val spending = row(date, 12000, TxKind.EXPENSE, null)
        val refund = row(date, -2000, TxKind.EXPENSE, null)
        assertEquals("−" + formatCents(10000), signedTotalText(movementsTotal(listOf(spending, refund), expensesOnly = false)))
        // An earning of 150.00 makes the total positive: plus sign.
        val earning = row(date, 15000, TxKind.INCOME, null)
        assertEquals("+" + formatCents(5000), signedTotalText(movementsTotal(listOf(spending, refund, earning), expensesOnly = false)))
        // The two rows of a transfer between accounts cancel: zero, no sign.
        val out = row(date, -5000, TxKind.TRANSFER, null)
        val into = row(date, 5000, TxKind.TRANSFER, null)
        assertEquals(formatCents(0), signedTotalText(movementsTotal(listOf(out, into), expensesOnly = false)))
        // A row in another currency counts with its main-currency amount (amountCents), not nativeCents.
        val foreign = spending.copy(amountCents = 2000, currency = "USD", nativeCents = 2500, rateState = RateState.FINAL)
        assertEquals("−" + formatCents(2000), signedTotalText(movementsTotal(listOf(foreign), expensesOnly = false)))
    }
}
