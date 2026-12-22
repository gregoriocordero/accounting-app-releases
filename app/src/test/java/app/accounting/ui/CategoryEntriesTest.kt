package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.displayName
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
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
 * Category entries on Robolectric, through the whole AppShell with synthetic rows only.
 * This month: two groceries rows (one a refund), one fuel row. The other month (same year): one groceries row.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CategoryEntriesTest {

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

    private val today = LocalDate.now()
    private val thisMonth = today.withDayOfMonth(1)
    // The other month of the same year (January uses the next month), so the year view holds both.
    private val other = if (today.monthValue > 1) today.minusMonths(1).withDayOfMonth(15) else today.plusMonths(1).withDayOfMonth(15)
    private val otherIsEarlier = other.isBefore(thisMonth)

    private fun str(id: Int): String = composeRule.activity.getString(id)
    private fun str(id: Int, arg: String): String = composeRule.activity.getString(id, arg)

    private fun name(key: String): String = runBlocking {
        db.categoryDao().getAll().first { it.key == key }.displayName(context)
    }

    private fun seedSpending() = runBlocking {
        repo.ensureDefaultCategories()
        val byKey = db.categoryDao().getAll().associateBy { it.key }
        suspend fun row(date: LocalDate, cents: Long, key: String, desc: String, store: Store, method: PaymentMethod) =
            repo.addExpense(
                ExpenseEntity(
                    date = date,
                    amountCents = cents,
                    description = desc,
                    categoryId = checkNotNull(byKey[key]).id,
                    store = store,
                    method = method,
                    source = Source.MANUAL,
                    sourceRef = null,
                    kind = TxKind.EXPENSE,
                ),
            )
        row(thisMonth, 1_250, "GROCERIES", "Synthetic shop", Store.BANK, PaymentMethod.DIRECT)
        // A refund: negative amount, lowers the groceries total.
        row(thisMonth.plusDays(1), -500, "GROCERIES", "Synthetic refund", Store.BANK, PaymentMethod.CREDIT_CARD)
        row(thisMonth.plusDays(2), 900, "FUEL_TOLLS", "Synthetic fuel", Store.BANK, PaymentMethod.DIRECT)
        row(other, 3_000, "GROCERIES", "Synthetic last", Store.CASH, PaymentMethod.DIRECT)
    }

    private fun seedEarnings() = runBlocking {
        repo.ensureDefaultCategories()
        val byKey = db.categoryDao().getAll().associateBy { it.key }
        suspend fun row(date: LocalDate, cents: Long, key: String, desc: String) = repo.addExpense(
            ExpenseEntity(
                date = date,
                amountCents = cents,
                description = desc,
                categoryId = checkNotNull(byKey[key]).id,
                store = Store.BANK,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
                kind = TxKind.INCOME,
            ),
        )
        row(thisMonth, 200_000, "SALARY", "Synthetic pay")
        row(thisMonth.plusDays(1), 50_000, "SIDE_INCOME", "Synthetic side")
        row(other, 100_000, "SALARY", "Synthetic earlier")
    }

    private fun show() {
        composeRule.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun tab(labelId: Int) {
        composeRule.onNode(hasText(str(labelId)) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    /** Legend row of a category (the row is clickable and carries its name). */
    /** The Summary tab on Earned. */
    private fun tabEarned() {
        tab(R.string.summary_title)
        composeRule.onNodeWithText(str(R.string.earned_label)).performClick()
        composeRule.waitForIdle()
    }

    private fun legendRow(categoryName: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(categoryName) and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText(categoryName) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    /** The list is there when its first row and its total are: the caption shows before the data. */
    private fun awaitList(row: String, total: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(row), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText(total), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** Refunds and other money back show "+" (as in Activity); spending shows "−". */
    private fun spent(cents: Long) = "−" + formatCents(cents)
    private fun received(cents: Long) = "+" + formatCents(cents)

    @Test
    fun spendingMonthListsOneCategoryAndAnEditReturnsToTheList() {
        seedSpending()
        show()
        tab(R.string.summary_title)
        legendRow(name("GROCERIES"))
        awaitList("Synthetic shop", formatCents(750))

        // Only this month's groceries: the shop, the refund (shown with "+"), the total 12,50 - 5,00.
        composeRule.waitUntilAtLeastOneExists(hasText("Synthetic shop"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("Synthetic shop").assertIsDisplayed()
        composeRule.onNodeWithText("Synthetic refund").assertIsDisplayed()
        composeRule.onNodeWithText(received(500)).assertIsDisplayed()
        composeRule.onNodeWithText(spent(1_250)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(750)).assertIsDisplayed()
        composeRule.onAllNodes(hasText("Synthetic fuel")).assertCountEquals(0)
        composeRule.onAllNodes(hasText("Synthetic last")).assertCountEquals(0)

        // Tap the shop: the edit screen for that row. Save 20,00 and the list shows the new amount and total.
        composeRule.onNodeWithText("Synthetic shop").performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_title_edit)), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("20,00")
        val saveLabel = str(R.string.edit_save)
        composeRule.waitUntilAtLeastOneExists(hasText(saveLabel) and isEnabled(), timeoutMillis = 10_000)
        composeRule.onNodeWithText(saveLabel).performScrollTo().assertIsEnabled().performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(spent(2_000)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(spent(2_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(1_500)).assertIsDisplayed()

        // Back: the Spending tab, with the same month still selected.
        back()
        composeRule.waitUntilAtLeastOneExists(hasText(monthShortLabel(YearMonth.from(thisMonth))), timeoutMillis = 10_000)
        composeRule.onNodeWithText(monthShortLabel(YearMonth.from(thisMonth))).assertIsDisplayed()

        // The other month: its groceries row only, then Back keeps that month.
        val navigate = if (otherIsEarlier) R.string.month_previous else R.string.month_next
        composeRule.onNodeWithContentDescription(str(navigate)).performClick()
        composeRule.waitForIdle()
        legendRow(name("GROCERIES"))
        awaitList("Synthetic last", formatCents(3_000))
        composeRule.onNodeWithText("Synthetic last").assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(3_000)).assertIsDisplayed()
        composeRule.onAllNodes(hasText("Synthetic shop")).assertCountEquals(0)
        back()
        composeRule.waitUntilAtLeastOneExists(hasText(monthShortLabel(YearMonth.from(other))), timeoutMillis = 10_000)
        composeRule.onNodeWithText(monthShortLabel(YearMonth.from(other))).assertIsDisplayed()
    }

    @Test
    fun earningsCategoryListsItsRowsAndAnEditReturnsToTheList() {
        seedEarnings()
        show()
        tabEarned()
        legendRow(name("SALARY"))
        awaitList("Synthetic pay", formatCents(200_000))

        composeRule.onNodeWithText("Synthetic pay").assertIsDisplayed()
        composeRule.onAllNodes(hasText("Synthetic side")).assertCountEquals(0)
        composeRule.onNodeWithText(formatCents(200_000)).assertIsDisplayed()

        // Edit the earning to 2100,00: the list shows it and the new total.
        composeRule.onNodeWithText("Synthetic pay").performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_title_edit_income)), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("2100")
        val saveLabel = str(R.string.edit_save)
        composeRule.waitUntilAtLeastOneExists(hasText(saveLabel) and isEnabled(), timeoutMillis = 10_000)
        composeRule.onNodeWithText(saveLabel).performScrollTo().assertIsEnabled().performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("+" + formatCents(210_000)), timeoutMillis = 10_000)
        composeRule.onNodeWithText("+" + formatCents(210_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(210_000)).assertIsDisplayed()

        back()
        composeRule.waitUntilAtLeastOneExists(hasText(monthShortLabel(YearMonth.from(thisMonth))), timeoutMillis = 10_000)
        composeRule.onNodeWithText(monthShortLabel(YearMonth.from(thisMonth))).assertIsDisplayed()
    }

    @Test
    fun yearModeListCoversTheWholeYear() {
        seedSpending()
        show()
        tab(R.string.summary_title)
        composeRule.onNodeWithText(str(R.string.tab_year)).performClick()
        composeRule.waitForIdle()
        legendRow(name("GROCERIES"))
        awaitList("Synthetic last", formatCents(3_750))

        // Both groceries months of the year and no fuel: 12,50 - 5,00 + 30,00.
        composeRule.onNodeWithText(today.year.toString()).assertIsDisplayed()
        composeRule.onNodeWithText("Synthetic last").assertIsDisplayed()
        composeRule.onNodeWithText("Synthetic shop").assertIsDisplayed()
        composeRule.onAllNodes(hasText("Synthetic fuel")).assertCountEquals(0)
        composeRule.onNodeWithText(formatCents(3_750)).assertIsDisplayed()

        back()
        composeRule.waitUntilAtLeastOneExists(hasText(today.year.toString()), timeoutMillis = 10_000)
        // Still in year mode: the month selector is not shown.
        composeRule.onAllNodes(hasText(monthShortLabel(YearMonth.from(thisMonth)))).assertCountEquals(0)
        composeRule.onNodeWithText(today.year.toString()).assertIsDisplayed()
    }

    @Test
    fun investmentIncomeListsTheSaleGainAndOpensTheTrade() {
        seedEarnings()
        runBlocking {
            repo.addTrade(thisMonth, "SYN", TradeSide.BUY, 10.0, 10_000, "", Store.BANK)
            repo.addTrade(thisMonth.plusDays(1), "SYN", TradeSide.SELL, 10.0, 15_000, "", Store.BANK)
        }
        show()
        tabEarned()
        legendRow(name("INVESTMENT_INCOME"))

        // The sale's profit of 50,00 is listed under its own label and counts in the total.
        // The gain rows load in their own flow: wait for them, or the asserts race.
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.gain_sale_gain, "SYN")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.gain_sale_gain, "SYN")).assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(formatCents(5_000))).fetchSemanticsNodes().size == 2
        }
        composeRule.onNodeWithText(str(R.string.gain_sale_gain, "SYN")).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_title_edit)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_title_edit)).assertIsDisplayed()
    }

    /** The entries list of [target] on its own (no AppShell), with the budget row on or off. */
    private fun showEntries(target: CategoryEntriesTarget, budgetsOn: Boolean) {
        composeRule.setContent {
            AppTheme {
                CategoryEntriesScreen(
                    repository = repo,
                    target = target,
                    period = BreakdownPeriod(),
                    onBack = {},
                    onOpenEntry = {},
                    onOpenTrade = {},
                    budgetsOn = budgetsOn,
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.entries_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    @Test
    fun budgetRowIsHiddenWhenBudgetsAreOff() {
        runBlocking { repo.ensureDefaultCategories() }
        val groceries = runBlocking { db.categoryDao().findByKey("GROCERIES")!! }
        showEntries(CategoryEntriesTarget(CategoryKind.EXPENSE, name("GROCERIES"), listOf(groceries.id)), budgetsOn = false)
        composeRule.onAllNodes(hasText(str(R.string.budgets_monthly))).assertCountEquals(0)
    }

    @Test
    fun budgetRowIsHiddenForIncome() {
        runBlocking { repo.ensureDefaultCategories() }
        val salary = runBlocking { db.categoryDao().findByKey("SALARY")!! }
        showEntries(CategoryEntriesTarget(CategoryKind.INCOME, name("SALARY"), listOf(salary.id)), budgetsOn = true)
        composeRule.onAllNodes(hasText(str(R.string.budgets_monthly))).assertCountEquals(0)
    }

    @Test
    fun budgetRowIsHiddenForSeveralCategories() {
        runBlocking { repo.ensureDefaultCategories() }
        val ids = runBlocking { listOf(db.categoryDao().findByKey("GROCERIES")!!.id, db.categoryDao().findByKey("FUEL_TOLLS")!!.id) }
        showEntries(CategoryEntriesTarget(CategoryKind.EXPENSE, "Two", ids), budgetsOn = true)
        composeRule.onAllNodes(hasText(str(R.string.budgets_monthly))).assertCountEquals(0)
    }
}
