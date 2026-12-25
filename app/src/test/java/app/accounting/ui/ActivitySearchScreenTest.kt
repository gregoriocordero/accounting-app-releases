package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
 * Activity search on Robolectric, through the whole AppShell. Synthetic rows only: Bakery (an expense last month),
 * Bakery sale (an earning this month), Salary (an earning this month).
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

    private fun seedRows() = runBlocking {
        repo.ensureDefaultCategories()
        val expenseId = db.categoryDao().findByKey(OTHER_CATEGORY_KEY)!!.id
        val incomeId = db.categoryDao().findByKey(OTHER_INCOME_CATEGORY_KEY)!!.id
        fun row(date: LocalDate, cents: Long, text: String, categoryId: Long, kind: TxKind) = ExpenseEntity(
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
        repo.addExpense(row(YearMonth.now().minusMonths(1).atDay(10), 1_000, "Bakery", expenseId, TxKind.EXPENSE))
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

    /** The total label for [n] listed rows, e.g. "Total · 2 entries". */
    private fun totalLabel(n: Int): String = composeRule.activity.resources.getQuantityString(R.plurals.search_total, n, n)

    /** The total's value node: the amount text also occurs in a result row, which is clickable, so the total is the one that is not. */
    private fun totalValue(cents: Long) = hasText(signedTotalText(cents)) and !hasClickAction()

    /** Any node whose text holds the localized total word and separator ("Total ·" / "Totale ·"), so no other text matches. */
    private fun totalWord() = hasText(totalLabel(1).substringBefore(" · ") + " ·", substring = true)

    @Test
    fun searchFindsOtherMonthsFiltersAndKeepsTheQueryAfterAnEntry() {
        seedRows()
        show()
        composeRule.onNode(hasText(str(R.string.activity_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("Salary") and hasClickAction(), timeoutMillis = 10_000)

        composeRule.onNodeWithContentDescription(str(R.string.search_open)).performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("bakery")
        composeRule.waitUntilAtLeastOneExists(hasText("Bakery") and hasClickAction(), timeoutMillis = 10_000)

        // Both rows match: the total is +10.00 (-10.00 spent, +20.00 earned), the label says 2 entries.
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText(totalLabel(2))).assertCountEquals(1)
        composeRule.onAllNodes(totalValue(1_000)).assertCountEquals(1)

        // Last month's row is found; the month selector is gone; the day header names the year.
        composeRule.onNode(hasText("Bakery") and hasClickAction()).assertIsDisplayed()
        composeRule.onNodeWithText("Bakery sale").assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.search_hint))).assertCountEquals(1)
        val lastMonth = YearMonth.now().minusMonths(1).atDay(10)
        val header = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault()).format(lastMonth)
        composeRule.onNodeWithText(header.replaceFirstChar { it.uppercaseChar() }).assertIsDisplayed()
        composeRule.onAllNodes(hasContentDescription(str(R.string.month_previous))).assertCountEquals(0)

        // The Spent filter keeps expenses only.
        composeRule.onNode(hasText(str(R.string.activity_filter_spent)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("Bakery") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText("Bakery sale")).assertCountEquals(0)
        // Spent: only the Bakery expense, the total is -10.00 and the label says 1 entry.
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(1)), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText(totalLabel(1))).assertCountEquals(1)
        composeRule.onAllNodes(totalValue(-1_000)).assertCountEquals(1)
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
        composeRule.onAllNodes(totalValue(1_000)).assertCountEquals(1)

        // Close clears the query and brings back the month view; the total goes with the search.
        composeRule.onNodeWithContentDescription(str(R.string.search_close)).performClick()
        composeRule.onNodeWithContentDescription(str(R.string.month_previous)).assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        composeRule.onAllNodes(hasText(totalLabel(2))).assertCountEquals(0)
        composeRule.onAllNodes(totalWord()).assertCountEquals(0)
    }
}
