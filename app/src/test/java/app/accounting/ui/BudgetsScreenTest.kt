package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.displayName
import app.accounting.model.CategoryKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Monthly budgets page on synthetic categories: expense categories only, a stored budget shown. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h3000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class BudgetsScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    @After
    fun closeDatabase() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    @Test
    fun listsExpenseCategoriesOnlyAndShowsTheStoredBudget() {
        runBlocking {
            repo.ensureDefaultCategories()
            repo.setCategoryBudget(db.categoryDao().findByKey("GROCERIES")!!.id, 30_000)
        }
        val all = runBlocking { db.categoryDao().getAll() }
        val expenseNames = all.filter { it.kind == CategoryKind.EXPENSE }.map { it.displayName(context) }
        val incomeOnlyNames = all.filter { it.kind == CategoryKind.INCOME }.map { it.displayName(context) } - expenseNames.toSet()

        composeRule.setContent {
            AppTheme { BudgetsScreen(repo, onBack = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(30_000)), timeoutMillis = 10_000)
        composeRule.waitForIdle()

        expenseNames.forEach { name -> composeRule.onAllNodesWithText(name).assertCountEquals(1) }
        incomeOnlyNames.forEach { name -> composeRule.onAllNodesWithText(name).assertCountEquals(0) }
        composeRule.onNodeWithText(formatCents(30_000)).assertIsDisplayed()
        // Every expense category without a budget says so; the one with a budget does not.
        composeRule.onAllNodesWithText(str(R.string.budgets_no_budget)).assertCountEquals(expenseNames.size - 1)
    }

    @Test
    fun emptyLedgerShowsEveryExpenseCategoryWithoutBudget() {
        runBlocking { repo.ensureDefaultCategories() }
        val expenseCount = runBlocking { db.categoryDao().getAll() }.count { it.kind == CategoryKind.EXPENSE }

        composeRule.setContent {
            AppTheme { BudgetsScreen(repo, onBack = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_no_budget)), timeoutMillis = 10_000)
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText(str(R.string.budgets_no_budget)).assertCountEquals(expenseCount)
    }
}
