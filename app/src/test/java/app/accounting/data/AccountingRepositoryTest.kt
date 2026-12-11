package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.importer.ImportedExpense
import app.accounting.importer.Rule
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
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

@RunWith(RobolectricTestRunner::class)
class AccountingRepositoryTest {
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
    fun ensureDefaultCategoriesIsIdempotent() = runTest {
        repo.ensureDefaultCategories()
        repo.ensureDefaultCategories()
        assertEquals(30, db.categoryDao().getAll().size)
    }

    @Test
    fun deletedDefaultStaysDeletedAfterEnsure() = runTest {
        repo.ensureDefaultCategories()
        repo.deleteCategory(categoryId("HOME"))

        repo.ensureDefaultCategories()

        assertEquals(29, db.categoryDao().getAll().size)
        assertNull(db.categoryDao().findByKey("HOME"))
    }

    @Test
    fun ruleOnDeletedDefaultRecreatesIt() = runTest {
        repo.ensureDefaultCategories()
        repo.deleteCategory(categoryId("HOME"))

        repo.replaceImported(emptyList(), listOf(Rule("SYNTHETIC", "HOME")))

        val home = db.categoryDao().findByKey("HOME")
        assertTrue(home != null)
        assertNull(home!!.customName)
        assertEquals(home.id, db.ruleDao().getAll().single().categoryId)
        assertEquals(1, db.categoryDao().getAll().count { it.key == "HOME" })
    }

    @Test
    fun currentRulesRoundTripsDefaultKeysAndCustomNames() = runTest {
        repo.ensureDefaultCategories()
        val rules = listOf(Rule("SYNTHETIC A", "HOME"), Rule("SYNTHETIC B", "Custom synthetic"))

        repo.replaceImported(emptyList(), rules)

        assertEquals(rules.toSet(), repo.currentRules().toSet())
    }

    @Test
    fun getExpenseReturnsStoredRowOrNull() = runTest {
        repo.ensureDefaultCategories()
        val id = repo.addExpense(expense("2031-05-05", 1500, categoryId("PETS"), Store.CASH, PaymentMethod.DIRECT))

        val stored = repo.getExpense(id)!!
        assertEquals(1500L, stored.amountCents)
        assertEquals(Store.CASH, stored.store)
        assertEquals(categoryId("PETS"), stored.categoryId)
        assertNull(repo.getExpense(id + 1000))
    }

    @Test
    fun addAndRenameValidateNames() = runTest {
        repo.ensureDefaultCategories()
        val gym = repo.addCategory("  Gym  ", CategoryKind.EXPENSE)
        assertEquals("Gym", db.categoryDao().getById(gym)!!.customName)

        rejects { repo.addCategory("   ", CategoryKind.EXPENSE) }
        rejects { repo.addCategory("gym", CategoryKind.EXPENSE) }

        val second = repo.addCategory("Second", CategoryKind.EXPENSE)
        rejects { repo.renameCategory(second, "GYM") }
        rejects { repo.renameCategory(second, " ") }
        repo.renameCategory(second, "Second")
        repo.renameCategory(gym, "Gym renamed")
        assertEquals("Gym renamed", db.categoryDao().getById(gym)!!.customName)
    }

    @Test
    fun deleteCategoryMovesExpensesToOtherAndDropsRules() = runTest {
        repo.ensureDefaultCategories()
        repo.replaceImported(emptyList(), listOf(Rule("SYNTHETIC", "Temporary")))
        val temp = customId("Temporary")
        val other = categoryId("OTHER")
        db.expenseDao().insert(expense("2031-03-10", 1200, temp))

        repo.deleteCategory(temp)

        assertEquals(listOf(other), allExpenses().map { it.categoryId })
        assertTrue(db.ruleDao().getAll().isEmpty())
        assertNull(db.categoryDao().getById(temp))
    }

    @Test
    fun deleteOtherIsRefused() = runTest {
        repo.ensureDefaultCategories()
        val other = categoryId("OTHER")
        rejects { repo.deleteCategory(other) }
        assertEquals(other, db.categoryDao().findByKey("OTHER")!!.id)
    }

    @Test
    fun replaceImportedKeepsManualAndReplacesImportedData() = runTest {
        repo.ensureDefaultCategories()
        val gym = repo.addCategory("Palestra test", CategoryKind.EXPENSE)
        repo.replaceImported(
            listOf(imported("2031-01-05", 500, "GROCERIES", ref = "synthetic!B1")),
            listOf(Rule("OLDRULE", "HOME")),
        )
        db.expenseDao().insert(expense("2031-01-06", 700, categoryId("DINING"), source = Source.MANUAL))

        repo.replaceImported(
            listOf(
                imported("2031-02-01", 100, "GROCERIES", ref = "synthetic!C1"),
                imported("2031-02-02", 200, "palestra TEST", ref = "synthetic!C2"),
                imported("2031-02-03", 300, "Brand New Synthetic", ref = "synthetic!C3"),
            ),
            listOf(Rule("NEWRULE", "Brand New Synthetic")),
        )

        val all = allExpenses()
        val manual = all.filter { it.source == Source.MANUAL }
        assertEquals(listOf(700L), manual.map { it.amountCents })

        val imports = all.filter { it.source == Source.IMPORT }.associateBy { it.sourceRef }
        assertEquals(setOf("synthetic!C1", "synthetic!C2", "synthetic!C3"), imports.keys)
        assertEquals(categoryId("GROCERIES"), imports.getValue("synthetic!C1").categoryId)
        assertEquals(gym, imports.getValue("synthetic!C2").categoryId)
        val brandNew = customId("Brand New Synthetic")
        assertEquals(brandNew, imports.getValue("synthetic!C3").categoryId)

        val rules = db.ruleDao().getAll()
        assertEquals(listOf("NEWRULE"), rules.map { it.pattern })
        assertEquals(brandNew, rules.single().categoryId)
        assertEquals(1, db.categoryDao().getAll().count { it.customName == "Brand New Synthetic" })
        assertEquals(1, db.categoryDao().getAll().count { it.customName?.equals("palestra test", true) == true })
    }

    @Test
    fun totalsByCategoryAndStoreMethodForMonth() = runTest {
        repo.ensureDefaultCategories()
        val home = categoryId("HOME")
        val dining = categoryId("DINING")
        val dao = db.expenseDao()
        dao.insert(expense("2031-03-01", 1000, home, Store.BANK, PaymentMethod.DIRECT))
        dao.insert(expense("2031-03-15", 250, home, Store.BANK, PaymentMethod.CREDIT_CARD))
        dao.insert(expense("2031-03-20", 400, dining, Store.CASH, PaymentMethod.DIRECT))
        dao.insert(expense("2031-04-02", 999, dining, Store.BANK, PaymentMethod.DIRECT))

        val from = LocalDate.of(2031, 3, 1)
        val to = LocalDate.of(2031, 3, 31)
        val byCategory = dao.observeTotalsByCategory(from, to).first()
            .associate { it.categoryId to it.total }
        assertEquals(mapOf(home to 1250L, dining to 400L), byCategory)

        val byStoreMethod = dao.observeTotalsByStoreMethod(from, to).first()
            .associate { (it.store to it.method) to it.total }
        assertEquals(
            mapOf(
                (Store.BANK to PaymentMethod.DIRECT) to 1000L,
                (Store.BANK to PaymentMethod.CREDIT_CARD) to 250L,
                (Store.CASH to PaymentMethod.DIRECT) to 400L,
            ),
            byStoreMethod,
        )
    }

    @Test
    fun setCategoryBudgetStoresAndRemovesBudget() = runTest {
        repo.ensureDefaultCategories()
        val id = categoryId("HOME")
        repo.setCategoryBudget(id, 50_000L)
        assertEquals(50_000L, db.categoryDao().getById(id)!!.budgetCents)
        repo.setCategoryBudget(id, null)
        assertNull(db.categoryDao().getById(id)!!.budgetCents)
    }

    @Test
    fun setCategoryBudgetRefusesZeroNegativeIncomeAndUnknownCategory() = runTest {
        repo.ensureDefaultCategories()
        val home = categoryId("HOME")
        val income = db.categoryDao().getAll().first { it.kind == CategoryKind.INCOME }.id
        rejects { repo.setCategoryBudget(home, 0L) }
        rejects { repo.setCategoryBudget(home, -1L) }
        rejects { repo.setCategoryBudget(income, 10_000L) }
        rejects { repo.setCategoryBudget(999_999L, 10_000L) }
        assertNull(db.categoryDao().getById(home)!!.budgetCents)
        assertNull(db.categoryDao().getById(income)!!.budgetCents)
    }

    private suspend fun rejects(block: suspend () -> Unit) {
        try {
            block()
        } catch (expected: IllegalArgumentException) {
            return
        }
        fail("expected IllegalArgumentException")
    }

    private suspend fun categoryId(key: String): Long = db.categoryDao().findByKey(key)!!.id

    private suspend fun customId(name: String): Long =
        db.categoryDao().getAll().single { it.customName == name }.id

    private suspend fun allExpenses(): List<ExpenseEntity> = db.expenseDao().getAll()

    private fun expense(
        date: String,
        cents: Long,
        categoryId: Long,
        store: Store = Store.BANK,
        method: PaymentMethod = PaymentMethod.DIRECT,
        source: Source = Source.MANUAL,
    ) = ExpenseEntity(
        date = LocalDate.parse(date),
        amountCents = cents,
        description = "synthetic",
        categoryId = categoryId,
        store = store,
        method = method,
        source = source,
        sourceRef = null,
    )

    private fun imported(
        date: String,
        cents: Long,
        target: String,
        ref: String,
    ) = ImportedExpense(
        date = LocalDate.parse(date),
        amountCents = cents,
        description = "synthetic",
        categoryTarget = target,
        store = Store.BANK,
        method = PaymentMethod.DIRECT,
        sourceRef = ref,
    )
}
