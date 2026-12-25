package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Activity search on Robolectric, through the whole AppShell. Synthetic rows only: Bakery (an expense last year),
 * Bakery sale (an earning this month), Salary (an earning this month), and in one test extra Bakery batch expenses.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class ActivitySearchScreenTest {

    companion object {
        // Runs before the activity starts: no update check, and the first-run tour stays out of the way.
        init {
            UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    private fun str(id: Int): String = composeRule.activity.getString(id)

    // Always in the previous calendar year, so the test does not depend on the day it runs.
    private val bakeryDate: LocalDate get() = LocalDate.of(LocalDate.now().year - 1, 6, 10)
    private val thisYear: Int get() = LocalDate.now().year
    private val lastYear: Int get() = thisYear - 1

    private fun row(date: LocalDate, cents: Long, text: String, categoryId: Long, kind: TxKind) = ExpenseEntity(
        date = date,
        amountCents = cents,
        description = text,
        categoryId = categoryId,
        store = Store.BANK,
        method = PaymentMethod.DIRECT,
        source = Source.MANUAL,
        sourceRef = null,
        kind = kind,
    )

    private fun seedRows() = runBlocking {
        repo.ensureDefaultCategories()
        val expenseId = db.categoryDao().findByKey(OTHER_CATEGORY_KEY)!!.id
        val incomeId = db.categoryDao().findByKey(OTHER_INCOME_CATEGORY_KEY)!!.id
        repo.addExpense(row(bakeryDate, 1_000, "Bakery", expenseId, TxKind.EXPENSE))
        repo.addExpense(row(YearMonth.now().atDay(1), 2_000, "Bakery sale", incomeId, TxKind.INCOME))
        repo.addExpense(row(YearMonth.now().atDay(1), 9_000, "Salary", incomeId, TxKind.INCOME))
    }

    private fun show() {
        composeRule.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    /** Opens the Activity tab, opens the search and types [query]; waits until a result row of it shows. */
    private fun searchFor(query: String) {
        composeRule.onNode(hasText(str(R.string.activity_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(str(R.string.search_open)), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(str(R.string.search_open)).performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput(query)
        composeRule.waitUntilAtLeastOneExists(hasText(query, substring = true, ignoreCase = true) and hasClickAction(), timeoutMillis = 10_000)
    }

    /** The total label for [n] listed rows, e.g. "Total · 2 entries". */
    private fun totalLabel(n: Int): String = composeRule.activity.resources.getQuantityString(R.plurals.search_total, n, n)

    /** The label of one year row, e.g. "2025 · 1 entry". */
    private fun yearLabel(year: Int, n: Int): String =
        composeRule.activity.resources.getQuantityString(R.plurals.search_year_total, n, year, n)

    /** The total's value node: the amount text also occurs in a result row, which is clickable, so the total is the one that is not. */
    private fun totalValue(cents: Long) = hasText(signedTotalText(cents)) and !hasClickAction()

    /** The Total row while it is a button (two or more years): its label and value are in the one clickable node. */
    private fun totalButton(n: Int, cents: Long) = hasText(totalLabel(n)) and hasText(signedTotalText(cents)) and hasClickAction()

    /** A year row's value: a plain text node, not clickable. */
    private fun yearValue(cents: Long) = hasText(signedTotalText(cents)) and !hasClickAction()

    /** Any node whose text holds the localized total word and separator ("Total ·" / "Totale ·"), so no other text matches. */
    private fun totalWord() = hasText(totalLabel(1).substringBefore(" · ") + " ·", substring = true)

    @Test
    fun searchFindsOtherYearsFiltersAndKeepsTheQueryAfterAnEntry() {
        seedRows()
        show()
        searchFor("bakery")

        // Both rows match: the total is +10.00 (-10.00 spent, +20.00 earned), the label says 2 entries.
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)
        composeRule.onAllNodes(totalButton(2, 1_000)).assertCountEquals(1)

        // Last year's row is found; the month selector is gone; the day header names the date.
        composeRule.onNode(hasText("Bakery") and hasClickAction()).assertIsDisplayed()
        composeRule.onNodeWithText("Bakery sale").assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.search_hint))).assertCountEquals(1)
        val header = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault()).format(bakeryDate)
        composeRule.onNodeWithText(header.replaceFirstChar { it.uppercaseChar() }).assertIsDisplayed()
        composeRule.onAllNodes(hasContentDescription(str(R.string.month_previous))).assertCountEquals(0)

        // The Spent filter keeps expenses only.
        composeRule.onNode(hasText(str(R.string.activity_filter_spent)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("Bakery") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText("Bakery sale")).assertCountEquals(0)
        // Spent: only the Bakery expense, one year, so the total is -10.00 and not a button; the label says 1 entry.
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(1)), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText(totalLabel(1))).assertCountEquals(1)
        composeRule.onAllNodes(totalValue(-1_000)).assertCountEquals(1)
        composeRule.onAllNodes(hasText(totalLabel(1)) and hasClickAction()).assertCountEquals(0)
        composeRule.onNode(hasText(str(R.string.activity_filter_all)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)

        // A miss shows "No results" and no total at all.
        composeRule.onNode(hasSetTextAction()).performTextReplacement("zzz")
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.search_no_results)), timeoutMillis = 10_000)
        composeRule.onAllNodes(totalWord()).assertCountEquals(0)

        // Open the row, come back: the query, the results and the total are still there.
        composeRule.onNode(hasSetTextAction()).performTextReplacement("bakery")
        composeRule.waitUntilAtLeastOneExists(hasText("Bakery") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)
        composeRule.onNode(hasText("Bakery") and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)
        back()
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasSetTextAction()).assert(hasText("bakery"))
        composeRule.onNode(hasText("Bakery") and hasClickAction()).assertIsDisplayed()
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText(totalLabel(2))).assertCountEquals(1)
        composeRule.onAllNodes(totalButton(2, 1_000)).assertCountEquals(1)

        // Close clears the query and brings back the month view; the total goes with the search.
        composeRule.onNodeWithContentDescription(str(R.string.search_close)).performClick()
        composeRule.onNodeWithContentDescription(str(R.string.month_previous)).assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        composeRule.onAllNodes(hasText(totalLabel(2))).assertCountEquals(0)
        composeRule.onAllNodes(totalWord()).assertCountEquals(0)
    }

    @Test
    fun searchTotalOpensTheYearRowsAndKeepsThemOpen() {
        seedRows()
        show()
        searchFor("bakery")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)

        // Two years: the Total is a button and the year rows are not shown.
        composeRule.onAllNodes(totalButton(2, 1_000)).assertCountEquals(1)
        composeRule.onAllNodes(hasText(yearLabel(thisYear, 1))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(yearLabel(lastYear, 1))).assertCountEquals(0)

        // Tap: both years are displayed, newest first, with their counts and signed sums.
        composeRule.onNode(totalButton(2, 1_000)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(yearLabel(thisYear, 1)).assertIsDisplayed()
        composeRule.onNodeWithText(yearLabel(lastYear, 1)).assertIsDisplayed()
        composeRule.onAllNodes(yearValue(2_000)).assertCountEquals(1)
        composeRule.onAllNodes(yearValue(-1_000)).assertCountEquals(1)

        // Tap again: the year rows are gone and the total is still there.
        composeRule.onNode(totalButton(2, 1_000)).performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText(yearLabel(thisYear, 1))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(yearLabel(lastYear, 1))).assertCountEquals(0)
        composeRule.onAllNodes(totalButton(2, 1_000)).assertCountEquals(1)

        // Open again, open an entry and come back: the years are still open.
        composeRule.onNode(totalButton(2, 1_000)).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Bakery sale") and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)
        back()
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis = 10_000)
        composeRule.onNodeWithText(yearLabel(thisYear, 1)).assertIsDisplayed()
        composeRule.onNodeWithText(yearLabel(lastYear, 1)).assertIsDisplayed()

        // Spent: one year, so the Total is not a button and no year rows are shown; the total is -10.00.
        composeRule.onNode(hasText(str(R.string.activity_filter_spent)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(1)), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText(totalLabel(1)) and hasClickAction()).assertCountEquals(0)
        composeRule.onAllNodes(totalValue(-1_000)).assertCountEquals(1)
        composeRule.onAllNodes(hasText(yearLabel(thisYear, 1))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(yearLabel(lastYear, 1))).assertCountEquals(0)
        composeRule.onNode(hasText(str(R.string.activity_filter_all)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)

        // X closes the search and the years; a new search starts closed.
        composeRule.onNodeWithContentDescription(str(R.string.search_close)).performClick()
        composeRule.onNodeWithContentDescription(str(R.string.search_open)).performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("bakery")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)
        composeRule.onAllNodes(totalButton(2, 1_000)).assertCountEquals(1)
        composeRule.onAllNodes(hasText(yearLabel(thisYear, 1))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(yearLabel(lastYear, 1))).assertCountEquals(0)
    }

    @Test
    fun yearRowsAreDisplayedAfterScrollingTheResultsDown() {
        seedRows()
        // 40 more Bakery expenses this year: the results scroll, so the first rows are off screen when the years open.
        val expenseId = runBlocking { db.categoryDao().findByKey(OTHER_CATEGORY_KEY)!!.id }
        runBlocking { repeat(40) { repo.addExpense(row(YearMonth.now().atDay(1), 100, "Bakery batch $it", expenseId, TxKind.EXPENSE)) } }
        show()
        searchFor("bakery")
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        composeRule.waitForIdle()

        // This year: 40 batches of -1.00 and the earning of +20.00 make 41 entries and -20.00; last year -10.00.
        composeRule.onNode(totalButton(42, -3_000)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(yearLabel(thisYear, 41)).assertIsDisplayed()
        composeRule.onNodeWithText(yearLabel(lastYear, 1)).assertIsDisplayed()
        composeRule.onAllNodes(yearValue(-2_000)).assertCountEquals(1)
        composeRule.onAllNodes(yearValue(-1_000)).assertCountEquals(1)
    }
}
