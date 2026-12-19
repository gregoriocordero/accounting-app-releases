package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.importer.ImportedExpense
import app.accounting.importer.Rule
import app.accounting.model.CategoryKind
import app.accounting.model.DEFAULT_INCOME_CATEGORY_KEYS
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TRANSFER_RULE_TARGET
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

/** Synthetic ledger data only: amounts and names are invented. */
@RunWith(RobolectricTestRunner::class)
class LedgerRepositoryTest {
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
    fun seedsExpenseAndIncomeDefaultsWithTheirKinds() = runTest {
        repo.ensureDefaultCategories()
        val income = repo.observeCategories(CategoryKind.INCOME).first()
        assertEquals(DEFAULT_INCOME_CATEGORY_KEYS.toSet(), income.mapNotNull { it.key }.toSet())
        assertEquals(6, income.size)
        assertEquals(24, repo.observeCategories(CategoryKind.EXPENSE).first().size)
    }

    @Test
    fun balancesCountAllFourKinds() = runTest {
        repo.ensureDefaultCategories()
        seedBalanceRows()

        val balances = repo.observeBalances().first()

        // BANK: 10000 opening + 3000 income - 1000 transfer out - 1200 spent + 200 refund
        assertEquals(mapOf(Store.BANK to 11000L, Store.CASH to 100L), balances)
    }

    @Test
    fun refundLowersSpentAndCategoryTotal() = runTest {
        repo.ensureDefaultCategories()
        seedBalanceRows()
        val from = LocalDate.of(2031, 1, 1)
        val to = LocalDate.of(2031, 1, 31)

        val byCategory = repo.observeTotalsByCategory(from, to).first().associate { it.categoryId to it.total }
        assertEquals(mapOf(cat("HOME") to 1000L, cat("DINING") to 400L), byCategory)

        val january = repo.observeMonthlyLedger(2031, Store.BANK).first()[0]
        assertEquals(1000L, january.spentCents)
        assertEquals(3000L, january.earnedCents)

        // Income, transfers and openings are not expenses.
        val expenseRows = repo.observeExpenses(from, to, null, null).first()
        assertEquals(setOf(1200L, -200L, 400L), expenseRows.map { it.amountCents }.toSet())
    }

    @Test
    fun monthlyLedgerHasTwelveMonthsWithEndBalancesAcrossYearBoundary() = runTest {
        repo.ensureDefaultCategories()
        seedLedgerRows()

        val bank = repo.observeMonthlyLedger(2031, Store.BANK).first()
        assertEquals((1..12).toList(), bank.map { it.period })
        assertEquals(PeriodTotals(1, 0, 300, 1200), bank[0])
        assertEquals(PeriodTotals(2, 0, 0, 1200), bank[1])
        assertEquals(PeriodTotals(3, 100, 0, 1300), bank[2])
        assertEquals(1300L, bank[11].endBalanceCents)

        // All stores: the CASH income of March adds to earned and to the balance.
        val all = repo.observeMonthlyLedger(2031, null).first()
        assertEquals(PeriodTotals(3, 1099, 0, 2299), all[2])
        assertEquals(1200L, all[0].endBalanceCents)
    }

    @Test
    fun monthlyLedgerForEmptyYearCarriesBalance() = runTest {
        repo.ensureDefaultCategories()
        seedLedgerRows()

        val empty = repo.observeMonthlyLedger(2040, Store.BANK).first()

        assertEquals(12, empty.size)
        assertEquals(1300L, empty.first().endBalanceCents)
        assertEquals(0L, empty.sumOf { it.earnedCents + it.spentCents })
    }

    @Test
    fun yearlyLedgerCoversFirstToLastYearAndYears() = runTest {
        repo.ensureDefaultCategories()
        seedLedgerRows()
        row("2033-02-01", 50, TxKind.INCOME, categoryId = cat("SALARY"))

        val yearly = repo.observeYearlyLedger(Store.BANK).first()

        assertEquals(
            listOf(
                PeriodTotals(2030, 500, 0, 1500),
                PeriodTotals(2031, 100, 300, 1300),
                PeriodTotals(2032, 0, 0, 1300),
                PeriodTotals(2033, 50, 0, 1350),
            ),
            yearly,
        )
        assertEquals(listOf(2030, 2031, 2033), repo.observeYears().first())
    }

    @Test
    fun yearlyLedgerIsEmptyWithoutRows() = runTest {
        repo.ensureDefaultCategories()
        assertTrue(repo.observeYearlyLedger(null).first().isEmpty())
        assertTrue(repo.observeYearlyCardSpending().first().isEmpty())
        assertTrue(repo.observeYears().first().isEmpty())
    }

    @Test
    fun categoryTrendIsMonthlyNetOfRefundsAndCountsOnlyItsCategory() = runTest {
        repo.ensureDefaultCategories()
        row("2031-01-10", 1000, TxKind.EXPENSE, categoryId = cat("HOME"))
        row("2031-01-20", -300, TxKind.EXPENSE, categoryId = cat("HOME"))
        row("2031-03-05", 250, TxKind.EXPENSE, categoryId = cat("HOME"))
        row("2031-01-21", 400, TxKind.EXPENSE, categoryId = cat("DINING"))
        row("2031-01-22", 900, TxKind.TRANSFER, categoryId = null)

        val trend = repo.observeCategoryTrend(cat("HOME"), yearly = false, year = 2031).first()

        assertEquals((1..12).toList(), trend.map { it.period })
        assertEquals(CategoryPeriodTotal(1, 700), trend[0])
        assertEquals(CategoryPeriodTotal(3, 250), trend[2])
        assertEquals(950L, trend.sumOf { it.totalCents })
        assertEquals(12, repo.observeCategoryTrend(cat("HOME"), yearly = false, year = 2040).first().size)
    }

    @Test
    fun categoryTrendYearlySpansTheYearsWithRowsAndIncomeIsIncluded() = runTest {
        repo.ensureDefaultCategories()
        seedLedgerRows()
        row("2033-02-01", 40, TxKind.EXPENSE, categoryId = cat("HOME"))

        val yearly = repo.observeCategoryTrend(cat("HOME"), yearly = true, year = 2031).first()
        assertEquals(
            listOf(CategoryPeriodTotal(2030, 0), CategoryPeriodTotal(2031, 300), CategoryPeriodTotal(2032, 0), CategoryPeriodTotal(2033, 40)),
            yearly,
        )
        // Income category: both March rows count, the CASH one too.
        val side = repo.observeCategoryTrend(cat("SIDE_INCOME"), yearly = false, year = 2031).first()
        assertEquals(CategoryPeriodTotal(3, 1099), side[2])
        assertEquals(1099L, side.sumOf { it.totalCents })
    }

    @Test
    fun categoryTrendIsEmptyYearlyWithoutRows() = runTest {
        repo.ensureDefaultCategories()
        assertTrue(repo.observeCategoryTrend(cat("HOME"), yearly = true, year = 2031).first().isEmpty())
    }

    @Test
    fun cardSeriesSplitCreditAndCorporateAndCountOnlyExpenses() = runTest {
        repo.ensureDefaultCategories()
        row("2031-01-10", 250, TxKind.EXPENSE, method = PaymentMethod.CREDIT_CARD, categoryId = cat("HOME"))
        row("2031-02-03", 400, TxKind.EXPENSE, method = PaymentMethod.CORPORATE_CARD, categoryId = cat("DINING"))
        // A reimbursement of the corporate charge cancels it out.
        row("2031-02-20", -400, TxKind.EXPENSE, method = PaymentMethod.CORPORATE_CARD, categoryId = cat("DINING"))
        row("2031-02-04", 90, TxKind.EXPENSE, method = PaymentMethod.DIRECT, categoryId = cat("HOME"))
        row("2031-02-05", 700, TxKind.INCOME, method = PaymentMethod.CREDIT_CARD, categoryId = cat("SALARY"))
        row("2032-07-01", 100, TxKind.EXPENSE, method = PaymentMethod.CREDIT_CARD, categoryId = cat("HOME"))
        row("2032-01-01", 60, TxKind.EXPENSE, method = PaymentMethod.CORPORATE_CARD, categoryId = cat("HOME"))

        val monthly = repo.observeMonthlyCardSpending(2031).first()
        assertEquals(12, monthly.size)
        assertEquals(CardTotals(1, 250, 0), monthly[0])
        assertEquals(CardTotals(2, 0, 0), monthly[1])
        assertEquals(CardTotals(3, 0, 0), monthly[2])

        val yearly = repo.observeYearlyCardSpending().first()
        assertEquals(listOf(CardTotals(2031, 250, 0), CardTotals(2032, 100, 60)), yearly)
    }

    @Test
    fun openingBalanceSetUpdateAndDelete() = runTest {
        repo.ensureDefaultCategories()

        repo.setOpeningBalance(Store.BANK, 5000, LocalDate.of(2031, 1, 1))
        assertEquals(5000L to LocalDate.of(2031, 1, 1), repo.observeManualOpenings().first()[Store.BANK]?.get("EUR"))

        repo.setOpeningBalance(Store.BANK, 7000, LocalDate.of(2031, 2, 1))
        repo.setOpeningBalance(Store.CASH, 300, LocalDate.of(2031, 1, 1))
        assertEquals(
            mapOf(Store.BANK to (7000L to LocalDate.of(2031, 2, 1)), Store.CASH to (300L to LocalDate.of(2031, 1, 1))),
            repo.observeManualOpenings().first().mapValues { it.value.getValue("EUR") },
        )
        assertEquals(2, db.expenseDao().getAll().count { it.kind == TxKind.OPENING })

        repo.setOpeningBalance(Store.BANK, 0, LocalDate.of(2031, 2, 1))
        assertNull(repo.observeManualOpenings().first()[Store.BANK]?.get("EUR"))
        assertEquals(mapOf(Store.BANK to 0L, Store.CASH to 300L), repo.observeBalances().first())
    }

    @Test
    fun manualOpeningSurvivesReplaceImported() = runTest {
        repo.ensureDefaultCategories()
        repo.setOpeningBalance(Store.POSTAL, 800, LocalDate.of(2031, 1, 1))

        repo.replaceImported(listOf(imported(TxKind.OPENING, null, 9000, "synthetic!O1")), emptyList())
        repo.replaceImported(emptyList(), emptyList())

        assertEquals(800L, repo.observeManualOpenings().first()[Store.POSTAL]?.get("EUR")?.first)
    }

    @Test
    fun deletingIncomeCategoryMovesRowsToOtherIncome() = runTest {
        repo.ensureDefaultCategories()
        val bonus = repo.addCategory("Synthetic bonus", CategoryKind.INCOME)
        repo.replaceImported(emptyList(), listOf(Rule("SYNTHETIC BONUS", "synthetic BONUS")))
        row("2031-04-01", 700, TxKind.INCOME, categoryId = bonus)
        assertEquals(bonus, db.ruleDao().getAll().single().categoryId)

        repo.deleteCategory(bonus)

        assertNull(db.categoryDao().getById(bonus))
        assertTrue(db.ruleDao().getAll().isEmpty())
        assertEquals(cat(OTHER_INCOME_CATEGORY_KEY), db.expenseDao().getAll().single().categoryId)
        rejects { repo.deleteCategory(cat(OTHER_INCOME_CATEGORY_KEY)) }
    }

    @Test
    fun replaceImportedResolvesEveryKindAndTransferRule() = runTest {
        repo.ensureDefaultCategories()
        val bonus = repo.addCategory("Synthetic bonus", CategoryKind.INCOME)

        repo.replaceImported(
            listOf(
                imported(TxKind.EXPENSE, "GROCERIES", 500, "synthetic!E1"),
                imported(TxKind.INCOME, "SALARY", 300000, "synthetic!I1"),
                imported(TxKind.INCOME, "SYNTHETIC bonus", 12000, "synthetic!I2"),
                imported(TxKind.INCOME, "Synthetic new income", 800, "synthetic!I3"),
                imported(TxKind.TRANSFER, null, -2000, "synthetic!T1"),
                imported(TxKind.OPENING, null, 9000, "synthetic!O1"),
            ),
            listOf(
                Rule("SYNTHETIC TRANSFER", TRANSFER_RULE_TARGET),
                Rule("SYNTHETIC PAY", "SIDE_INCOME"),
                Rule("SYNTHETIC GROCERY", "GROCERIES"),
                Rule("SYNTHETIC BONUS", "Synthetic bonus"),
            ),
        )

        val rows = db.expenseDao().getAll().associateBy { it.sourceRef }
        assertEquals(cat("GROCERIES"), rows.getValue("synthetic!E1").categoryId)
        assertEquals(TxKind.EXPENSE, rows.getValue("synthetic!E1").kind)
        assertEquals(cat("SALARY"), rows.getValue("synthetic!I1").categoryId)
        assertEquals(bonus, rows.getValue("synthetic!I2").categoryId)
        val newIncome = rows.getValue("synthetic!I3").categoryId!!
        assertEquals(TxKind.INCOME, rows.getValue("synthetic!I3").kind)
        assertEquals(CategoryKind.INCOME, db.categoryDao().getById(newIncome)!!.kind)
        assertEquals("Synthetic new income", db.categoryDao().getById(newIncome)!!.customName)
        assertNull(rows.getValue("synthetic!T1").categoryId)
        assertEquals(TxKind.TRANSFER, rows.getValue("synthetic!T1").kind)
        assertNull(rows.getValue("synthetic!O1").categoryId)
        assertEquals(TxKind.OPENING, rows.getValue("synthetic!O1").kind)

        val rules = db.ruleDao().getAll().associateBy { it.pattern }
        assertNull(rules.getValue("SYNTHETIC TRANSFER").categoryId)
        assertEquals(cat("SIDE_INCOME"), rules.getValue("SYNTHETIC PAY").categoryId)
        assertEquals(bonus, rules.getValue("SYNTHETIC BONUS").categoryId)
        assertEquals(TRANSFER_RULE_TARGET, repo.currentRules().single { it.pattern == "SYNTHETIC TRANSFER" }.target)
        assertEquals(setOf("synthetic bonus", "synthetic new income"), repo.customIncomeNames())

        // Balance of BANK: opening + transfer + income - expense.
        assertEquals(9000L - 2000 + 300000 + 12000 + 800 - 500, repo.observeBalances().first()[Store.BANK])
        // Only the expense row is an expense.
        assertEquals(listOf(500L), repo.observeExpenses(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 12, 31), null, null).first().map { it.amountCents })
    }

    @Test
    fun importedRefundLowersCategoryTotalAndMonthSpent() = runTest {
        repo.ensureDefaultCategories()
        repo.replaceImported(
            listOf(
                imported(TxKind.EXPENSE, "GROCERIES", 1000, "synthetic!E1"),
                imported(TxKind.EXPENSE, "GROCERIES", -300, "synthetic!E2"),
            ),
            emptyList(),
        )

        val from = LocalDate.of(2031, 1, 1)
        val to = LocalDate.of(2031, 1, 31)
        assertEquals(mapOf(cat("GROCERIES") to 700L), repo.observeTotalsByCategory(from, to).first().associate { it.categoryId to it.total })
        val january = repo.observeMonthlyLedger(2031, Store.BANK).first()[0]
        assertEquals(700L, january.spentCents)
        assertEquals(-700L, january.endBalanceCents)
    }

    @Test
    fun replaceImportedDropsManualOpeningOnlyForStoresWithImportedOpening() = runTest {
        repo.ensureDefaultCategories()
        repo.setOpeningBalance(Store.BANK, 5000, LocalDate.of(2031, 1, 1))
        repo.setOpeningBalance(Store.CASH, 300, LocalDate.of(2031, 1, 1))

        repo.replaceImported(listOf(imported(TxKind.OPENING, null, 9000, "synthetic!O1")), emptyList())

        assertNull(repo.observeManualOpenings().first()[Store.BANK]?.get("EUR"))
        assertEquals(300L to LocalDate.of(2031, 1, 1), repo.observeManualOpenings().first()[Store.CASH]?.get("EUR"))
        assertEquals(mapOf(Store.BANK to 9000L, Store.CASH to 300L), repo.observeBalances().first())
    }

    @Test
    fun importedNonPositiveIncomeIsRefused() = runTest {
        repo.ensureDefaultCategories()
        rejects {
            repo.replaceImported(listOf(imported(TxKind.INCOME, "SALARY", -5, "synthetic!X1")), emptyList())
        }
    }

    /** Synthetic January 2031, BANK unless stated. */
    private suspend fun seedBalanceRows() {
        row("2030-12-31", 10000, TxKind.OPENING, categoryId = null)
        row("2031-01-02", 3000, TxKind.INCOME, categoryId = cat("SALARY"))
        row("2031-01-03", -1000, TxKind.TRANSFER, categoryId = null)
        row("2031-01-04", 1200, TxKind.EXPENSE, categoryId = cat("HOME"))
        row("2031-01-05", -200, TxKind.EXPENSE, categoryId = cat("HOME"))
        row("2031-01-06", 500, TxKind.TRANSFER, store = Store.CASH, categoryId = null)
        row("2031-01-07", 400, TxKind.EXPENSE, store = Store.CASH, categoryId = cat("DINING"))
    }

    /** Synthetic ledger: opening 1000 in 2030, income 500 in Dec 2030, spend 300 in Jan 2031, income 100 in Mar 2031. */
    private suspend fun seedLedgerRows() {
        row("2030-06-01", 1000, TxKind.OPENING, categoryId = null)
        row("2030-12-15", 500, TxKind.INCOME, categoryId = cat("GIFTS_RECEIVED"))
        row("2031-01-10", 300, TxKind.EXPENSE, categoryId = cat("HOME"))
        row("2031-03-05", 100, TxKind.INCOME, categoryId = cat("SIDE_INCOME"))
        row("2031-03-05", 999, TxKind.INCOME, store = Store.CASH, categoryId = cat("SIDE_INCOME"))
    }

    private suspend fun row(
        date: String,
        cents: Long,
        kind: TxKind,
        store: Store = Store.BANK,
        method: PaymentMethod = PaymentMethod.DIRECT,
        categoryId: Long?,
    ) {
        db.expenseDao().insert(
            ExpenseEntity(
                date = LocalDate.parse(date),
                amountCents = cents,
                description = "synthetic",
                categoryId = categoryId,
                store = store,
                method = method,
                source = Source.MANUAL,
                sourceRef = null,
                kind = kind,
            ),
        )
    }

    private suspend fun cat(key: String): Long = db.categoryDao().findByKey(key)!!.id

    private fun imported(kind: TxKind, target: String?, cents: Long, ref: String) = ImportedExpense(
        date = LocalDate.of(2031, 1, 15),
        amountCents = cents,
        description = "synthetic",
        categoryTarget = target,
        store = Store.BANK,
        method = PaymentMethod.DIRECT,
        sourceRef = ref,
        kind = kind,
    )

    private suspend fun rejects(block: suspend () -> Unit) {
        try {
            block()
        } catch (expected: IllegalArgumentException) {
            return
        }
        fail("expected IllegalArgumentException")
    }
}
