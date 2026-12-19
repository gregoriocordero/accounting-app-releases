package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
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
import app.accounting.data.CurrencyEntity
import app.accounting.data.ExpenseEntity
import app.accounting.data.RateEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Home with other currencies: the total in the main currency at the latest rates, each account's row, the rates note,
 * and a missing rate. Synthetic data only: the rate of USD is 0.9 euro, so 50 USD is 45 euro; the rates are stored by
 * hand (no request). Robolectric.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class HomeCurrenciesTest {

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

    /** One euro of USD: 0.9 euro for 1 USD stored as the EUR rate per USD, with EUR's rates read on [day]. */
    private fun storeEuroRate(perUsd: Double? = 0.9) = runBlocking {
        db.currencyDao().upsertAll(listOf(CurrencyEntity("EUR", main = true, ratesThrough = day)))
        if (perUsd != null) db.rateDao().upsertAll(listOf(RateEntity("EUR", day, perUsd)))
    }

    /** An opening balance in [code] of [native] units (its main value [booked]), as the forms store a foreign row. */
    private fun foreignOpening(store: Store, code: String, native: Long, booked: Long) = runBlocking {
        db.expenseDao().insert(
            ExpenseEntity(
                date = day, amountCents = booked, description = "", categoryId = null, store = store,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.OPENING,
                currency = code, nativeCents = native, rateState = RateState.MANUAL,
            ),
        )
    }

    private fun showHome() {
        composeRule.setContent {
            AppTheme {
                HomeScreen(
                    repository = repo,
                    onAddExpense = {},
                    onAddEarning = {},
                    onAddTransfer = {},
                    onAddTrade = {},
                    onOpenInvestments = {},
                    onOpenSettings = {},
                    onOpenMovements = {},
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
    }

    @Test
    fun withOnlyTheMainCurrencyTheRowsAreAsBefore() {
        val store = runBlocking { repo.addAccount("Savings") }
        runBlocking { repo.setOpeningBalance(store, 1000L, day) }
        showHome()
        composeRule.waitUntilAtLeastOneExists(hasText("Savings"), timeoutMillis = 10_000)
        // The total and the account both read 10,00 euro.
        composeRule.onAllNodesWithText(formatCents(1000L)).assertCountEquals(2)
        composeRule.onAllNodesWithText(str(R.string.home_total), substring = true).assertCountEquals(1)
        composeRule.onAllNodesWithText("Rates:", substring = true).assertCountEquals(0)
    }

    @Test
    fun anAccountInOneOtherCurrencyShowsItsOwnAmountAndTheEuroValueUnderIt() {
        storeEuroRate()
        val store = runBlocking { repo.addAccount("Savings") }
        runBlocking { repo.setAccountCurrencies(store, listOf("USD")) }
        foreignOpening(store, "USD", native = 5000, booked = 4500)
        showHome()
        composeRule.waitUntilAtLeastOneExists(hasText("Savings"), timeoutMillis = 10_000)
        val own = formatCents(5000L, currency = "USD")
        val euro = strf(R.string.cur_approx, formatCents(4500L))
        composeRule.onNodeWithText(own).assertIsDisplayed()
        composeRule.onNodeWithText(euro).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Savings, $own, $euro")).assertIsDisplayed()
        val date = DateTimeFormatter.ofPattern(str(R.string.cur_rates_date_pattern), Locale.getDefault()).format(day)
        composeRule.onNodeWithText(strf(R.string.cur_rates_date, date)).assertIsDisplayed()
    }

    @Test
    fun anAccountInEuroAndDollarsShowsTheTotalAndTheAmountOfEachCurrency() {
        storeEuroRate()
        val store = runBlocking { repo.addAccount("Savings") }
        runBlocking { repo.setAccountCurrencies(store, listOf("EUR", "USD")) }
        runBlocking { repo.setOpeningBalance(store, 1000L, day) }
        foreignOpening(store, "USD", native = 5000, booked = 4500)
        showHome()
        composeRule.waitUntilAtLeastOneExists(hasText("Savings"), timeoutMillis = 10_000)
        val amounts = "${formatCents(1000L)} · ${formatCents(5000L, currency = "USD")}"
        // The total and the account's row both read 55,00 euro.
        composeRule.onAllNodesWithText(formatCents(5500L)).assertCountEquals(2)
        composeRule.onNodeWithText(amounts).assertIsDisplayed()
    }

    @Test
    fun aCurrencyWithoutARateIsLeftOutAndNamed() {
        storeEuroRate(perUsd = null)
        val store = runBlocking { repo.addAccount("Savings") }
        runBlocking { repo.setAccountCurrencies(store, listOf("USD")) }
        foreignOpening(store, "USD", native = 5000, booked = 4500)
        showHome()
        composeRule.waitUntilAtLeastOneExists(hasText("Savings"), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(5000L, currency = "USD")).assertIsDisplayed()
        // Once under the account and once in the rates note under the total (which also names the rates' day).
        composeRule.onAllNodesWithText(strf(R.string.cur_no_rate, "USD"), substring = true).assertCountEquals(2)
    }
}
