package app.accounting.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.room.Room
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.activity.ComponentActivity
import java.time.LocalDate
import java.time.YearMonth

/**
 * Summary screen on Robolectric with synthetic rows only: two income categories in the current month,
 * one in the previous month, and an expense that must never appear.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class SummaryScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    private val today = LocalDate.now()
    // The previous month of the same year, so the year view holds both months (January uses the next month).
    private val other = if (today.monthValue > 1) today.minusMonths(1).withDayOfMonth(15) else today.plusMonths(1).withDayOfMonth(15)
    private val thisMonth = today.withDayOfMonth(1)

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun percentText(p: Int): String = composeRule.activity.getString(R.string.percent, p)

    private fun seed() = runBlocking {
        repo.ensureDefaultCategories()
        val byKey = db.categoryDao().getAll().associateBy { it.key }
        suspend fun row(date: LocalDate, cents: Long, key: String, kind: TxKind) = repo.addExpense(
            ExpenseEntity(
                date = date,
                amountCents = cents,
                description = "Synthetic $key",
                categoryId = checkNotNull(byKey[key]).id,
                store = Store.BANK,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
                kind = kind,
            ),
        )
        row(thisMonth, 200_000, "SALARY", TxKind.INCOME)
        row(thisMonth.plusDays(1), 50_000, "SIDE_INCOME", TxKind.INCOME)
        row(other, 100_000, "SALARY", TxKind.INCOME)
        // An expense in the same month: it must not show on the earned side.
        row(thisMonth.plusDays(2), 77_777, "GROCERIES", TxKind.EXPENSE)
    }

    /** Summary with its own Spent/Earned state, starting on [earned]. */
    private fun showScreen(
        earned: Boolean = true,
        period: BreakdownPeriod = BreakdownPeriod(),
        onOpenMovements: (MovementsTarget) -> Unit = {},
    ) {
        composeRule.setContent {
            AppTheme {
                var isEarned by remember { mutableStateOf(earned) }
                SummaryScreen(repo, period, isEarned, onEarned = { isEarned = it }, onOpenEntries = {}, onOpenMovements = onOpenMovements, onOpenBudgets = {})
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.summary_title)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** Legend row of one category: its amount and its rounded share, e.g. "€2,000.00" and "80%". */
    private fun assertLegend(cents: Long, percent: Int) {
        composeRule.onNodeWithText(formatCents(cents)).assertIsDisplayed()
        composeRule.onNodeWithText(percentText(percent)).assertIsDisplayed()
    }

    @Test
    fun monthViewShowsEachIncomeCategoryWithItsShare() {
        runBlocking { seed() }
        showScreen()

        assertLegend(200_000, 80)
        assertLegend(50_000, 20)
        // Centre of the donut: the month's total.
        composeRule.onNodeWithText(formatCents(250_000)).assertIsDisplayed()
        // The previous month's row and the expense are not in this month.
        composeRule.onAllNodes(hasText(formatCents(100_000), substring = true)).assertCountEquals(0)
        composeRule.onAllNodes(hasText(formatCents(77_777), substring = true)).assertCountEquals(0)
        composeRule.onAllNodes(hasText(str(R.string.by_payment_method))).assertCountEquals(0)
    }

    @Test
    fun yearViewSumsTheMonths() {
        runBlocking { seed() }
        showScreen()

        composeRule.onNodeWithText(str(R.string.tab_year)).performClick()
        composeRule.waitForIdle()
        // Salary: 2000,00 + 1000,00 = 3000,00 of 3500,00 (86%); side income 500,00 (14%).
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(300_000)), timeoutMillis = 10_000)
        assertLegend(300_000, 86)
        assertLegend(50_000, 14)
        composeRule.onNodeWithText(formatCents(350_000)).assertIsDisplayed()
        composeRule.onAllNodes(hasText(formatCents(77_777), substring = true)).assertCountEquals(0)
    }

    @Test
    fun emptyPeriodShowsTheEmptyText() {
        showScreen()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.earnings_empty)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.earnings_empty)).assertIsDisplayed()
    }

    @Test
    fun spendingShowsPaymentMethodsAndNoIncome() {
        runBlocking { seed() }
        showScreen(earned = false)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.by_payment_method)), timeoutMillis = 10_000)
        composeRule.waitForIdle()

        composeRule.onAllNodes(hasText(formatCents(77_777), substring = true)).onFirst().assertIsDisplayed()
        composeRule.onAllNodes(hasText(formatCents(200_000), substring = true)).assertCountEquals(0)
        assertEquals(1, composeRule.onAllNodes(hasText(str(R.string.by_payment_method))).fetchSemanticsNodes().size)
    }

    /** The Spent | Earned chips stay inside the 24 dp page margin, in both states. */
    @Test
    fun spentEarnedChipsStayInsideTheMargin() {
        val marginPx = 24 * composeRule.activity.resources.displayMetrics.density
        fun chipRight(label: Int): Float = composeRule.onNode(hasText(str(label)) and isSelectable()).fetchSemanticsNode().boundsInRoot.right
        showScreen(earned = false)
        val rootRight = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.right
        assertTrue("Earned chip ends at ${chipRight(R.string.earned_label)}", chipRight(R.string.earned_label) <= rootRight - marginPx)
        composeRule.onNodeWithText(str(R.string.earned_label)).performClick()
        composeRule.waitForIdle()
        assertTrue("Earned chip ends at ${chipRight(R.string.earned_label)} when selected", chipRight(R.string.earned_label) <= rootRight - marginPx)
    }

    @Test
    fun switchingSpentToEarnedKeepsTheChosenMonth() {
        runBlocking { seed() }
        // The previous month: it has earnings only, so a reset to the current month would show other totals.
        val period = BreakdownPeriod(month = YearMonth.from(other))
        showScreen(earned = false, period = period)
        composeRule.onNodeWithText(str(R.string.spending_empty)).assertIsDisplayed()

        composeRule.onNodeWithText(str(R.string.earned_label)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(100_000)), timeoutMillis = 10_000)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(monthShortLabel(YearMonth.from(other))).assertIsDisplayed()
        // One category: its value is also the centre total, so only the percent identifies the legend row.
        composeRule.onNodeWithText(percentText(100)).assertIsDisplayed()
        composeRule.onAllNodes(hasText(formatCents(100_000))).onFirst().assertIsDisplayed()
        composeRule.onAllNodes(hasText(formatCents(250_000))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(str(R.string.by_payment_method))).assertCountEquals(0)
    }

    @Test
    fun aUserAccountRowOpensItsExpenses() {
        val savings = runBlocking {
            repo.ensureDefaultCategories()
            val store = repo.addAccount("Savings")
            repo.addExpense(
                ExpenseEntity(
                    date = thisMonth.plusDays(3),
                    amountCents = 4_200,
                    description = "Synthetic",
                    categoryId = db.categoryDao().findByKey("GROCERIES")!!.id,
                    store = store,
                    method = PaymentMethod.DIRECT,
                    source = Source.MANUAL,
                    sourceRef = null,
                    kind = TxKind.EXPENSE,
                ),
            )
            store
        }
        var target: MovementsTarget? = null
        showScreen(earned = false, onOpenMovements = { target = it })
        composeRule.waitUntilAtLeastOneExists(hasText("Savings") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText("Savings") and hasClickAction()).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Savings") and hasClickAction()).performClick()
        composeRule.waitForIdle()

        val t = requireNotNull(target)
        assertEquals("Savings", t.title)
        assertEquals(savings, t.store)
        assertTrue(t.expensesOnly)
        assertEquals(emptyList<PaymentMethod>(), t.methods)
    }
}
