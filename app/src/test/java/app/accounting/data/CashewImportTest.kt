package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.importer.CashewRow
import app.accounting.importer.ImportedExpense
import app.accounting.importer.Rule
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Synthetic data only: every account, title and category is invented. */
@RunWith(RobolectricTestRunner::class)
class CashewImportTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository
    private val day = LocalDate.of(2032, 1, 5)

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

    private fun cashew(category: String?, cents: Long, kind: TxKind, account: String = "Main Account", row: Int = 2) =
        CashewRow(day, cents, kind, "synthetic $row", account, category, row, "EUR")

    /** Expense 12.50 Food, refund 4.00 Food, salary 1500.00, transfer out 200.00, transfer in 200.00 to Savings, loan in 900.00. */
    private fun sample() = listOf(
        cashew("Food", 1250, TxKind.EXPENSE, row = 2),
        cashew("Food", -400, TxKind.EXPENSE, row = 3),
        cashew("Work", 150000, TxKind.INCOME, row = 4),
        cashew(null, -20000, TxKind.TRANSFER, row = 5),
        cashew(null, 20000, TxKind.TRANSFER, account = "Savings", row = 6),
        cashew(null, 90000, TxKind.TRANSFER, row = 7),
    )

    private suspend fun storeNamed(name: String): Store =
        repo.observeAccounts().first().single { it.name == name }.store

    private suspend fun cashewRows() = db.expenseDao().getAll().filter { it.source == Source.CASHEW }

    @Test
    fun balancesPerAccountAfterTheImport() = runTest {
        repo.replaceCashew(sample(), mapOf("Main Account" to null, "Savings" to null))
        val balances = repo.observeBalances().first()
        // Income 1500.00 + transfers (-200.00 + 900.00) - expenses (12.50 - 4.00)
        assertEquals(2191_50L, balances.getValue(storeNamed("Main Account")))
        assertEquals(200_00L, balances.getValue(storeNamed("Savings")))
    }

    @Test
    fun secondImportReplacesTheFirstWithoutDuplicates() = runTest {
        val accounts = mapOf("Main Account" to null, "Savings" to null)
        repo.replaceCashew(sample(), accounts)
        repo.replaceCashew(sample(), accounts)
        assertEquals(6, cashewRows().size)
        assertEquals(listOf("Main Account", "Savings"), repo.observeAccounts().first().mapNotNull { it.name })
        assertEquals(1, db.categoryDao().getAll().count { it.customName == "Food" })

        repo.replaceCashew(sample().drop(1), accounts)
        assertEquals(5, cashewRows().size)
        assertEquals(1, db.categoryDao().getAll().count { it.customName == "Food" })
    }

    @Test
    fun workbookAndManualRowsAndRulesSurviveACashewImport() = runTest {
        repo.replaceImported(
            listOf(
                ImportedExpense(
                    date = day, amountCents = 500, description = "workbook", categoryTarget = "GROCERIES",
                    store = Store.BANK, method = PaymentMethod.DIRECT, sourceRef = "2032!B2",
                ),
            ),
            rules = listOf(Rule("synthetic", "GROCERIES")),
        )
        repo.addExpense(
            ExpenseEntity(
                date = day, amountCents = 300, description = "manual", categoryId = null, store = Store.CASH,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.TRANSFER,
            ),
        )
        repo.replaceCashew(sample(), mapOf("Main Account" to null, "Savings" to null))
        val all = db.expenseDao().getAll()
        assertEquals(1, all.count { it.source == Source.IMPORT })
        assertEquals(1, all.count { it.source == Source.MANUAL })
        assertEquals(1, db.ruleDao().getAll().size)
    }

    @Test
    fun workbookImportDoesNotDeleteCashewRows() = runTest {
        repo.replaceCashew(sample(), mapOf("Main Account" to null, "Savings" to null))
        repo.replaceImported(emptyList(), emptyList())
        assertEquals(6, cashewRows().size)
    }

    @Test
    fun existingAccountIsUsedAndANullStoreCreatesOne() = runTest {
        val existing = repo.addAccount("Existing")
        repo.replaceCashew(sample(), mapOf("Main Account" to null, "Savings" to existing))
        assertEquals(existing, cashewRows().single { it.store == existing }.store)
        assertEquals(listOf("Existing", "Main Account"), repo.observeAccounts().first().mapNotNull { it.name }.sorted())
    }

    @Test
    fun nameOfAnExistingAccountIsReused() = runTest {
        val existing = repo.addAccount("main account")
        repo.replaceCashew(sample(), mapOf("Main Account" to null, "Savings" to null))
        assertEquals(existing, cashewRows().first { it.description == "synthetic 2" }.store)
        assertEquals(listOf("main account", "Savings"), repo.observeAccounts().first().mapNotNull { it.name })
    }

    @Test
    fun namesWithTheSameFirst30CharactersShareOneAccount() = runTest {
        val first = "A".repeat(30) + "one"
        val second = "A".repeat(30) + "two"
        repo.replaceCashew(
            listOf(cashew(null, -100, TxKind.TRANSFER, account = first, row = 2), cashew(null, -100, TxKind.TRANSFER, account = second, row = 3)),
            mapOf(first to null, second to null),
        )
        assertEquals(1, cashewRows().map { it.store }.toSet().size)
        assertEquals(listOf("A".repeat(30)), repo.observeAccounts().first().mapNotNull { it.name }.filter { it.startsWith("A") })
    }

    @Test
    fun aDefaultCategoryKeyUsesTheDefaultCategory() = runTest {
        repo.ensureDefaultCategories()
        val groceries = db.categoryDao().findByKey("GROCERIES")!!
        repo.replaceCashew(listOf(cashew("GROCERIES", 1250, TxKind.EXPENSE)), mapOf("Main Account" to null))
        assertEquals(groceries.id, cashewRows().single().categoryId)
        assertEquals(1, db.categoryDao().getAll().count { it.key == "GROCERIES" })
    }

    @Test
    fun anUnknownNameCreatesACustomCategoryOfItsKind() = runTest {
        repo.replaceCashew(listOf(cashew("Pocket money", 1500, TxKind.INCOME)), mapOf("Main Account" to null))
        val category = db.categoryDao().getAll().single { it.customName == "Pocket money" }
        assertEquals(CategoryKind.INCOME, category.kind)
        assertEquals(category.id, cashewRows().single().categoryId)
    }

    @Test
    fun aBlankCategoryGoesToOther() = runTest {
        repo.ensureDefaultCategories()
        repo.replaceCashew(listOf(cashew("  ", 1250, TxKind.EXPENSE)), mapOf("Main Account" to null))
        assertEquals(db.categoryDao().findByKey("OTHER")!!.id, cashewRows().single().categoryId)
    }

    @Test
    fun aMissingAccountKeyThrowsAndLeavesTheRowsUnchanged() = runTest {
        repo.replaceCashew(sample(), mapOf("Main Account" to null, "Savings" to null))
        val before = cashewRows()
        val refused = try {
            repo.replaceCashew(sample() + cashew(null, 100, TxKind.TRANSFER, account = "Unknown", row = 9), mapOf("Main Account" to null, "Savings" to null))
            false
        } catch (e: IllegalArgumentException) {
            true
        }
        assertTrue("A row with no account key must be refused", refused)
        assertEquals(before, cashewRows())
    }
}
