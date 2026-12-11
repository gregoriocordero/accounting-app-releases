package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.ui.MovementsTarget
import app.accounting.ui.movementsTotal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** The rows behind a total: store, month, method and expenses-only filters, and the balance agreement. Synthetic data only. */
@RunWith(RobolectricTestRunner::class)
class MovementsRepositoryTest {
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

    private suspend fun add(date: LocalDate, cents: Long, store: Store, method: PaymentMethod, kind: TxKind) {
        val categoryKey = if (kind == TxKind.INCOME) OTHER_INCOME_CATEGORY_KEY else OTHER_CATEGORY_KEY
        repo.addExpense(
            ExpenseEntity(
                date = date,
                amountCents = cents,
                description = "Synthetic row",
                categoryId = db.categoryDao().findByKey(categoryKey)!!.id,
                store = store,
                method = method,
                source = Source.MANUAL,
                sourceRef = null,
                kind = kind,
            ),
        )
    }

    private suspend fun seed() {
        repo.ensureDefaultCategories()
        add(LocalDate.of(2026, 3, 5), 1_000, Store.BANK, PaymentMethod.DIRECT, TxKind.EXPENSE)
        add(LocalDate.of(2026, 3, 6), 2_000, Store.BANK, PaymentMethod.CREDIT_CARD, TxKind.EXPENSE)
        add(LocalDate.of(2026, 3, 7), -500, Store.BANK, PaymentMethod.CREDIT_CARD, TxKind.EXPENSE)
        add(LocalDate.of(2026, 3, 1), 9_000, Store.BANK, PaymentMethod.DIRECT, TxKind.INCOME)
        add(LocalDate.of(2026, 3, 5), 300, Store.CASH, PaymentMethod.DIRECT, TxKind.EXPENSE)
        add(LocalDate.of(2026, 4, 2), 700, Store.BANK, PaymentMethod.DIRECT, TxKind.EXPENSE)
    }

    @Test
    fun bankRowsOfAllDatesAreNewestFirstAndTotalIsTheBalance() = runTest {
        seed()

        val rows = repo.observeMovements(MovementsTarget.FIRST_DAY, MovementsTarget.LAST_DAY, Store.BANK, false, emptyList()).first()
        assertEquals(
            listOf(LocalDate.of(2026, 4, 2), LocalDate.of(2026, 3, 7), LocalDate.of(2026, 3, 6), LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 1)),
            rows.map { it.date },
        )
        assertEquals(5_800L, movementsTotal(rows, false))
        assertEquals(5_800L, repo.observeBalances().first()[Store.BANK])
    }

    @Test
    fun cardRowsOfMarchIncludeTheRefund() = runTest {
        seed()

        val rows = repo.observeMovements(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), Store.BANK, true, listOf(PaymentMethod.CREDIT_CARD)).first()
        assertEquals(2, rows.size)
        assertEquals(1_500L, movementsTotal(rows, true))
    }

    @Test
    fun cashRowsWithoutMethodFilterListEveryMethod() = runTest {
        seed()

        val rows = repo.observeMovements(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), Store.CASH, true, emptyList()).first()
        assertEquals(1, rows.size)
        assertEquals(300L, movementsTotal(rows, true))
    }

    @Test
    fun directRowsOfMarchExcludeIncomeWhenExpensesOnly() = runTest {
        seed()

        val rows = repo.observeMovements(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), Store.BANK, true, listOf(PaymentMethod.DIRECT)).first()
        assertEquals(1, rows.size)
        assertEquals(1_000L, rows.single().amountCents)
    }
}
