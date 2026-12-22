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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.displayName
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** The Budgets section of the Summary tab on synthetic rows: this month, Spent only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h3000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class BudgetSummaryTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)
    private val thisMonth = LocalDate.now().withDayOfMonth(1)

    @After
    fun closeDatabase() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    /** Groceries 300,00 of 400,00 (left 100,00); Dining 125,00 of 100,00 (over 25,00); Travel a refund only, 0 of 500,00; Fuel nothing, 0 of 200,00. */
    private fun seed() = runBlocking {
        repo.ensureDefaultCategories()
        val byKey = db.categoryDao().getAll().associateBy { it.key }
        suspend fun row(cents: Long, key: String) = repo.addExpense(
            ExpenseEntity(
                date = thisMonth.plusDays(1),
                amountCents = cents,
                description = "Synthetic $key",
                categoryId = checkNotNull(byKey[key]).id,
                store = Store.BANK,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
                kind = TxKind.EXPENSE,
            ),
        )
        repo.setCategoryBudget(checkNotNull(byKey["GROCERIES"]).id, 40_000)
        repo.setCategoryBudget(checkNotNull(byKey["DINING"]).id, 10_000)
        repo.setCategoryBudget(checkNotNull(byKey["TRAVEL"]).id, 50_000)
        repo.setCategoryBudget(checkNotNull(byKey["FUEL_TOLLS"]).id, 20_000)
        row(30_000, "GROCERIES")
        row(12_500, "DINING")
        row(-5_000, "TRAVEL")
    }

    /** Only the Categories, no budget: the empty state. */
    private fun seedCategories() = runBlocking { repo.ensureDefaultCategories() }

    private fun showScreen(
        period: BreakdownPeriod = BreakdownPeriod(),
        earned: Boolean = false,
        budgetsOn: Boolean = true,
        onOpenEntries: (CategoryEntriesTarget) -> Unit = {},
        onOpenBudgets: () -> Unit = {},
    ) {
        composeRule.setContent {
            AppTheme {
                var isEarned by remember { mutableStateOf(earned) }
                SummaryScreen(
                    repo, period, isEarned, onEarned = { isEarned = it },
                    onOpenEntries = onOpenEntries, onOpenMovements = {}, budgetsOn = budgetsOn,
                    onOpenBudgets = onOpenBudgets,
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.summary_title)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    @Test
    fun rowsShowSpentOfBudgetAndLeftOrOver() {
        runBlocking { seed() }
        showScreen()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_title)), timeoutMillis = 10_000)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(30_000), formatCents(40_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_left, formatCents(10_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(12_500), formatCents(10_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_over, formatCents(2_500))).assertIsDisplayed()
        // A refund-only category counts as nothing spent.
        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(0), formatCents(50_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_left, formatCents(50_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(0), formatCents(20_000))).assertIsDisplayed()
    }

    @Test
    fun rowsSortedByShareUsedHighestFirst() {
        runBlocking { seed() }
        showScreen()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_title)), timeoutMillis = 10_000)
        composeRule.waitForIdle()

        // The row texts are unique; the legend shows the category names too.
        val diningY = composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(12_500), formatCents(10_000)))
            .fetchSemanticsNode().positionInRoot.y
        val groceriesY = composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(30_000), formatCents(40_000)))
            .fetchSemanticsNode().positionInRoot.y
        assertTrue("Dining (125%) is above Groceries (75%)", diningY < groceriesY)
    }

    @Test
    fun yearModeShowsTwelveTimesTheBudgetsAndTheTotal() {
        runBlocking { seed() }
        showScreen()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_title)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.tab_year)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_title_year)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(str(R.string.budgets_title)).assertCountEquals(0)

        // The year's spending against 12 monthly budgets: Groceries 300,00 of 4800,00; Dining 125,00 of 1200,00.
        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(30_000), formatCents(480_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_left, formatCents(450_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(12_500), formatCents(120_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_left, formatCents(107_500))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(0), formatCents(600_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(0), formatCents(240_000))).assertIsDisplayed()
        // The total: 425,00 of 14400,00, the sum of the four rows.
        composeRule.onNodeWithText(str(R.string.budgets_total)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(42_500), formatCents(1_440_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_left, formatCents(1_397_500))).assertIsDisplayed()
        composeRule.onAllNodesWithText(str(R.string.budgets_spent_of, formatCents(30_000), formatCents(40_000))).assertCountEquals(0)
    }

    @Test
    fun monthModeShowsTheTotalOfTheRowsFirst() {
        runBlocking { seed() }
        showScreen()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        // 425,00 of 1200,00 (the four monthly budgets), and it is the first row under the header.
        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(42_500), formatCents(120_000))).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_left, formatCents(77_500))).assertIsDisplayed()
        val totalY = composeRule.onNodeWithText(str(R.string.budgets_total)).fetchSemanticsNode().positionInRoot.y
        val diningY = composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(12_500), formatCents(10_000)))
            .fetchSemanticsNode().positionInRoot.y
        assertTrue("The total is above the rows", totalY < diningY)
    }

    @Test
    fun noTotalRowWithOnlyOneBudget() {
        runBlocking {
            repo.ensureDefaultCategories()
            repo.setCategoryBudget(checkNotNull(db.categoryDao().findByKey("GROCERIES")).id, 40_000)
        }
        showScreen()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_spent_of, formatCents(0), formatCents(40_000))), timeoutMillis = 10_000)
        composeRule.onAllNodesWithText(str(R.string.budgets_total)).assertCountEquals(0)
    }

    @Test
    fun emptyStateShowsAndItsTapOpensTheBudgetsPage() {
        seedCategories()
        var taps = 0
        showScreen(onOpenBudgets = { taps++ })
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_add)), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_title)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.budgets_add)).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, taps)
    }

    @Test
    fun emptyStateShowsInYearMode() {
        seedCategories()
        showScreen()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_add)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.tab_year)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_title_year)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.budgets_add)).assertIsDisplayed()
    }

    @Test
    fun tappingABudgetRowOpensItsCategoryForThePeriod() {
        runBlocking { seed() }
        val opened = mutableListOf<CategoryEntriesTarget>()
        showScreen(onOpenEntries = { opened.add(it) })
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_spent_of, formatCents(30_000), formatCents(40_000))), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.budgets_spent_of, formatCents(30_000), formatCents(40_000))).performClick()
        composeRule.waitForIdle()
        val groceries = runBlocking { db.categoryDao().findByKey("GROCERIES")!!.displayName(context) }
        val id = runBlocking { db.categoryDao().findByKey("GROCERIES")!!.id }
        assertEquals(listOf(CategoryEntriesTarget(CategoryKind.EXPENSE, groceries, listOf(id))), opened)
    }

    @Test
    fun noSectionInEarned() {
        runBlocking { seed() }
        showScreen()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_title)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.earned_label)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.earnings_empty)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(str(R.string.budgets_title)).assertCountEquals(0)
    }

    @Test
    fun budgetsOffHidesTheSectionButKeepsTheLegend() {
        runBlocking { seed() }
        showScreen(budgetsOn = false)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.by_payment_method)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(str(R.string.budgets_title)).assertCountEquals(0)
        composeRule.onAllNodesWithText(str(R.string.budgets_spent_of, formatCents(30_000), formatCents(40_000))).assertCountEquals(0)
        composeRule.onAllNodesWithText(formatCents(30_000)).onFirst().assertIsDisplayed()
    }
}
