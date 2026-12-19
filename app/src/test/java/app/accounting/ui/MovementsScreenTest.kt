package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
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

/**
 * The movements list (tapping a Home account balance or a Spending payment method) on Robolectric, through the whole AppShell.
 * Synthetic rows only, all in the current month: Salary (bank income), Bakery (bank expense), Kiosk (cash expense).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class MovementsScreenTest {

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
        val month = LocalDate.now().withDayOfMonth(1)
        repo.addExpense(
            ExpenseEntity(
                date = month,
                amountCents = 9_000,
                description = "Salary",
                categoryId = incomeId,
                store = Store.BANK,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
                kind = TxKind.INCOME,
            ),
        )
        repo.addExpense(
            ExpenseEntity(
                date = month.plusDays(1),
                amountCents = 1_000,
                description = "Bakery",
                categoryId = expenseId,
                store = Store.BANK,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
                kind = TxKind.EXPENSE,
            ),
        )
        repo.addExpense(
            ExpenseEntity(
                date = month.plusDays(2),
                amountCents = 300,
                description = "Kiosk",
                categoryId = expenseId,
                store = Store.CASH,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
                kind = TxKind.EXPENSE,
            ),
        )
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

    @Test
    fun bankRowOpensBankMovements() {
        seedRows()
        show()
        composeRule.onNode(hasText(str(R.string.store_bank)) and hasClickAction()).performClick()

        composeRule.waitUntilAtLeastOneExists(hasText("Salary"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("Bakery").assertIsDisplayed()
        composeRule.onAllNodes(hasText("Kiosk")).assertCountEquals(0)
        composeRule.onNodeWithText(str(R.string.movements_balance)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(8_000)).assertIsDisplayed()

        composeRule.onNode(hasText("Bakery") and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_title_edit)), timeoutMillis = 10_000)

        back()
        composeRule.waitUntilAtLeastOneExists(hasText("Salary"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("Salary").assertIsDisplayed()

        back()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
    }

    @Test
    fun editFromActivityReturnsToActivity() {
        seedRows()
        show()
        composeRule.onNode(hasText(str(R.string.activity_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("Bakery") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText("Bakery") and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)

        composeRule.onNode(hasText(str(R.string.edit_save)) and hasClickAction()).performClick()
        composeRule.waitUntilDoesNotExist(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)
        // The tab label also reads Activity; the screen title is the node without a click action.
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.activity_title)) and !hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.activity_title)) and !hasClickAction()).assertIsDisplayed()
        composeRule.waitUntilAtLeastOneExists(hasText("Bakery"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("Bakery").assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.home_total))).assertCountEquals(0)
    }

    @Test
    fun cashBucketOpensCashExpenses() {
        seedRows()
        show()
        composeRule.onNode(hasText(str(R.string.summary_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.store_cash)) and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.store_cash)) and hasClickAction()).performScrollTo().performClick()

        composeRule.waitUntilAtLeastOneExists(hasText("Kiosk"), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText("Bakery")).assertCountEquals(0)
        composeRule.onNodeWithText(formatCents(300)).assertIsDisplayed()
    }

    @Test
    fun activityKeepsItsMonthAfterEditing() {
        runBlocking {
            repo.ensureDefaultCategories()
            val expenseId = db.categoryDao().findByKey(OTHER_CATEGORY_KEY)!!.id
            repo.addExpense(
                ExpenseEntity(
                    date = YearMonth.now().minusMonths(1).atDay(10),
                    amountCents = 1_000,
                    description = "Bakery",
                    categoryId = expenseId,
                    store = Store.BANK,
                    method = PaymentMethod.DIRECT,
                    source = Source.MANUAL,
                    sourceRef = null,
                    kind = TxKind.EXPENSE,
                ),
            )
        }
        show()
        composeRule.onNode(hasText(str(R.string.activity_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(str(R.string.month_previous)), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(str(R.string.month_previous)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("Bakery") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText("Bakery") and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)

        back()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.activity_title)) and !hasClickAction(), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText("Bakery"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("Bakery").assertIsDisplayed()
        composeRule.onNodeWithText(monthShortLabel(YearMonth.now().minusMonths(1))).assertIsDisplayed()
    }
}

