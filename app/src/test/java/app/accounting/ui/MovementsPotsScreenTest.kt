package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotMoveEntity
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * The whole-account page with pots: the donut, its legend, the not-covered line and the activity under them. Robolectric,
 * synthetic data only: a bank of 1 000.00 with the pots Emergency (300.00) and Holiday (200.00); Free is 500.00.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class MovementsPotsScreenTest {

    companion object {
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
    private val bankTarget = MovementsTarget(
        title = "Bank", subtitle = "", from = MovementsTarget.FIRST_DAY, to = MovementsTarget.LAST_DAY,
        store = Store.BANK, expensesOnly = false, methods = emptyList(), totalLabel = "Balance",
    )

    @After
    fun tearDown() {
        // The screen leaves composition before the database closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun strf(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    /** Income of 1 000.00 in Bank, and optionally the pots Emergency (300.00) and Holiday (200.00). */
    private fun seed(pots: Boolean = true) = runBlocking {
        repo.ensureDefaultCategories()
        val incomeId = db.categoryDao().findByKey(OTHER_INCOME_CATEGORY_KEY)!!.id
        repo.addExpense(
            ExpenseEntity(
                date = today, amountCents = 100_000, description = "Savings deposit", categoryId = incomeId,
                store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.INCOME,
            ),
        )
        if (pots) {
            val emergency = repo.addPot("Emergency")
            val holiday = repo.addPot("Holiday")
            repo.addPotMove(PotMoveEntity(potId = emergency, date = today, cents = 30_000, store = Store.BANK, currency = "EUR"))
            repo.addPotMove(PotMoveEntity(potId = holiday, date = today, cents = 20_000, store = Store.BANK, currency = "EUR"))
        }
    }

    private fun show(potsOn: Boolean = true, onOpenPot: (Long) -> Unit = {}) {
        composeRule.setContent {
            AppTheme { MovementsScreen(repo, bankTarget, onBack = {}, onOpen = {}, potsOn = potsOn, onOpenPot = onOpenPot) }
        }
        composeRule.waitForIdle()
    }

    /** The donut's description starts with its centre caption and total (the account's "Balance"). */
    private fun chartDescription(): String = "Balance ${formatCents(100_000)}"

    @Test
    fun chartShowsTheTotalAndTheLegendWithAmountsAndShares() {
        seed()
        show()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(chartDescription(), substring = true), timeoutMillis = 10_000)
        // On opening, without scrolling: the chart is the first item of the list.
        composeRule.onNode(hasContentDescription(chartDescription(), substring = true)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(30_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(20_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(50_000)).assertIsDisplayed()
        composeRule.onNodeWithText("Emergency").assertIsDisplayed()
        composeRule.onNodeWithText("Holiday").assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.pot_free)).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.percent, 30)).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.percent, 20)).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.percent, 50)).assertIsDisplayed()
    }

    @Test
    fun tapOnAPotRowOpensThatPot() {
        seed()
        var opened = -1L
        show(onOpenPot = { opened = it })
        composeRule.waitUntilAtLeastOneExists(hasText("Holiday") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText("Holiday") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        val holidayId = runBlocking { repo.observePots().first().single { it.name == "Holiday" }.id }
        assertEquals(holidayId, opened)
    }

    @Test
    fun freeHasNoClickAction() {
        seed()
        show()
        composeRule.waitUntilAtLeastOneExists(hasText("Emergency"), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText(str(R.string.pot_free)) and hasClickAction()).assertCountEquals(0)
        composeRule.onNode(hasText(str(R.string.pot_free))).assertIsDisplayed()
    }

    @Test
    fun activityOfTheAccountIsListedUnderTheChart() {
        seed()
        runBlocking {
            repo.addExpense(
                ExpenseEntity(
                    date = today, amountCents = 1_200, description = "Bakery",
                    categoryId = db.categoryDao().findByKey(OTHER_CATEGORY_KEY)!!.id,
                    store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                ),
            )
        }
        show()
        composeRule.waitUntilAtLeastOneExists(hasText("Emergency"), timeoutMillis = 10_000)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Bakery"))
        composeRule.onNodeWithText("Bakery").assertIsDisplayed()
    }

    @Test
    fun potsOffShowsTheOldHero() {
        seed()
        show(potsOn = false)
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(100_000)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(100_000)).assertIsDisplayed()
        composeRule.onAllNodes(hasContentDescription(chartDescription(), substring = true)).assertCountEquals(0)
        composeRule.onAllNodesWithText("Emergency").assertCountEquals(0)
    }

    @Test
    fun accountWithNothingSetAsideShowsTheOldHero() {
        seed(pots = false)
        show()
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(100_000)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(100_000)).assertIsDisplayed()
        composeRule.onAllNodes(hasContentDescription(chartDescription(), substring = true)).assertCountEquals(0)
    }

    @Test
    fun otherCurrencyLineStaysUnderTheChart() {
        seed()
        runBlocking {
            repo.addExpense(
                ExpenseEntity(
                    date = today, amountCents = 45_000, description = "Dollar deposit",
                    categoryId = db.categoryDao().findByKey(OTHER_INCOME_CATEGORY_KEY)!!.id,
                    store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.INCOME,
                    currency = "USD", nativeCents = 50_000, rateState = RateState.MANUAL,
                ),
            )
        }
        show()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(chartDescription(), substring = true), timeoutMillis = 10_000)
        // The account's own line (each currency, missing rate) stays on the page, as under its hero on Home.
        // The amounts line (" · " between currencies) ; the activity row of the same deposit shows the amount alone.
        composeRule.onNode(hasText(" · " + formatCents(50_000, currency = "USD"), substring = true)).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.cur_no_rate, "USD"), substring = true).assertIsDisplayed()
    }

    @Test
    fun moneySetAsideAboveTheBalanceIsNamedAsNotCovered() {
        seed()
        runBlocking {
            // 700.00 spent from the free money leaves 300.00 in Bank; the pots hold 500.00, so 200.00 is not covered.
            repo.addExpense(
                ExpenseEntity(
                    date = today, amountCents = 70_000, description = "Car repair",
                    categoryId = db.categoryDao().findByKey(OTHER_CATEGORY_KEY)!!.id,
                    store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                ),
            )
        }
        show()
        val line = strf(R.string.pot_uncovered, "Bank", formatCents(20_000, currency = "EUR"))
        composeRule.waitUntilAtLeastOneExists(hasText(line), timeoutMillis = 10_000)
        composeRule.onNodeWithText(line).assertIsDisplayed()
    }
}
