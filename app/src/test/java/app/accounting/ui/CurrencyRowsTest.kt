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
import app.accounting.data.ExpenseEntity
import app.accounting.data.RateEntity
import app.accounting.model.CategoryKind
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth

/**
 * Rows in another currency on the lists: Activity rows, the Movements of one account and Category entries show the
 * row's own amount, with its main-currency value under it; totals stay in the main currency. Synthetic data only: a
 * dollar row of 50 that is 46 euro, and a euro row of 10. Robolectric.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CurrencyRowsTest {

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
    private val day = LocalDate.of(2026, 3, 1)

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun strf(id: Int, arg: String): String = composeRule.activity.getString(id, arg)

    /** A row in dollars: 50 USD, 46 euro in the main currency. */
    private fun dollarRow(store: Store = Store.BANK, categoryId: Long? = null, kind: TxKind = TxKind.EXPENSE) = ExpenseEntity(
        date = day, amountCents = 4600, description = "Synthetic", categoryId = categoryId, store = store,
        method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = kind,
        currency = "USD", nativeCents = 5000, rateState = RateState.FINAL,
    )

    @Test
    fun activityRowShowsItsOwnAmountAndTheMainValueUnderIt() {
        val row = dollarRow()
        composeRule.setContent {
            AppTheme { ActivityRow(row, categoryName = "Food", onOpen = {}, accounts = emptyList()) }
        }
        composeRule.onNodeWithText("−" + formatCents(5000L, currency = "USD")).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.cur_approx, formatCents(4600L)), substring = true).assertIsDisplayed()
    }

    private fun savingsAccountWithDollars(latestRate: Boolean = false): Store {
        val store = runBlocking { repo.addAccount("Savings") }
        runBlocking {
            // Synthetic rate: 1 euro is 0.9 dollars, so 50 dollars is 45 euro at the latest rate.
            if (latestRate) db.rateDao().upsertAll(listOf(RateEntity("EUR", day, 0.9)))
            repo.setAccountCurrencies(store, listOf("EUR", "USD"))
            repo.setOpeningBalance(store, 1000L, day)
            db.expenseDao().insert(dollarRow(store = store, kind = TxKind.OPENING).copy(rateState = RateState.MANUAL))
        }
        return store
    }

    @Test
    fun wholeAccountOpenedFromHomeShowsTheHomeValueAsItsHero() {
        val store = savingsAccountWithDollars(latestRate = true)
        composeRule.setContent {
            AppTheme {
                MovementsScreen(
                    repository = repo,
                    target = MovementsTarget("Savings", "", MovementsTarget.FIRST_DAY, MovementsTarget.LAST_DAY, store, false, emptyList(), "Balance"),
                    onBack = {},
                    onOpen = {},
                )
            }
        }
        // Home's value of the account: 10 euro plus 50 dollars at the latest rate (45 euro), not the booked 46.
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(5500L)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(5500L)).assertIsDisplayed()
        // The per-currency amounts sit under the hero, not as rows of their own.
        // The supporting line under the hero: the amounts of each currency, with the separator (the row below shows the dollar alone).
        composeRule.onAllNodes(hasText(formatCents(5000L, currency = "USD"), substring = true) and hasText("·", substring = true))
            .get(0).assertIsDisplayed()
        composeRule.onAllNodesWithText("USD").assertCountEquals(0)
    }

    @Test
    fun monthOpenedFromTrendsKeepsTheBookedSumAndTheRowsPerCurrency() {
        val store = savingsAccountWithDollars()
        composeRule.setContent {
            AppTheme {
                MovementsScreen(
                    repository = repo,
                    target = MovementsTarget("Savings", "", day, day.withDayOfMonth(31), store, false, emptyList(), "Balance"),
                    onBack = {},
                    onOpen = {},
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText("USD"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("USD").assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(5000L, currency = "USD")).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(5600L)).assertIsDisplayed()
    }

    @Test
    fun transferInAnotherCurrencyWithZeroMainCentsStillReadsAsTo() {
        // 100 VND is 0 euro after rounding: the direction comes from the own amount, not from the main one.
        val row = dollarRow(store = Store.BANK, kind = TxKind.TRANSFER).copy(
            description = "", currency = "VND", nativeCents = -100L, amountCents = 0L,
        )
        val peer = Store.CASH
        composeRule.setContent {
            AppTheme { ActivityRow(row, categoryName = null, onOpen = {}, accounts = emptyList(), peer = peer) }
        }
        composeRule.onNodeWithText(strf(R.string.transfer_row_to, str(R.string.edit_seg_cash))).assertIsDisplayed()
        composeRule.onAllNodesWithText(strf(R.string.transfer_row_from, str(R.string.edit_seg_cash))).assertCountEquals(0)
    }

    @Test
    fun categoryEntriesShowTheOwnAmountAndTheTotalStaysInTheMainCurrency() {
        runBlocking { repo.ensureDefaultCategories() }
        val other = runBlocking { repo.observeCategories().first() }.first { it.key == OTHER_CATEGORY_KEY && it.kind == CategoryKind.EXPENSE }
        runBlocking { db.expenseDao().insert(dollarRow(categoryId = other.id)) }
        composeRule.setContent {
            AppTheme {
                CategoryEntriesScreen(
                    repository = repo,
                    target = CategoryEntriesTarget(CategoryKind.EXPENSE, "Other", listOf(other.id)),
                    period = BreakdownPeriod(yearly = false, month = YearMonth.of(2026, 3), year = 2026),
                    onBack = {},
                    onOpenEntry = {},
                    onOpenTrade = {},
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(strf(R.string.cur_approx, formatCents(4600L)), substring = true), timeoutMillis = 10_000)
        composeRule.onNodeWithText("−" + formatCents(5000L, currency = "USD")).assertIsDisplayed()
        // The page total is the main-currency sum: one row, 46 euro.
        composeRule.onAllNodesWithText(formatCents(4600L)).assertCountEquals(1)
    }
}
