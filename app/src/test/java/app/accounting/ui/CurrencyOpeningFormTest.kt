package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.CurrencyEntity
import app.accounting.data.RateEntity
import app.accounting.model.RateState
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
 * Opening balances per currency, on Robolectric. Synthetic data only: the account is "Synthetic both", holding EUR and
 * USD, next to Bank and Cash. The rate is invented: yesterday's close, stored as units per USD.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CurrencyOpeningFormTest {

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
    private val yesterdayText = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
        .format(LocalDate.now().minusDays(1))
    private val yesterday = LocalDate.now().minusDays(1)

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private val save get() = str(R.string.edit_save)
    private val inEuro get() = str(R.string.edit_in_main, "EUR")

    private fun seedEurRate() = runBlocking {
        db.rateDao().upsertAll(listOf(RateEntity("EUR", yesterday, 0.9371)))
        db.currencyDao().upsertAll(listOf(CurrencyEntity("EUR", main = true, ratesThrough = LocalDate.of(2031, 12, 31))))
    }

    private fun both(): Store = runBlocking {
        repo.addAccount("Synthetic both").also { repo.setAccountCurrencies(it, listOf("EUR", "USD")) }
    }

    private fun showOpenings(ensure: suspend (String, LocalDate) -> Boolean = { _, _ -> true }) {
        // The main currency is a global state: pinned here, since other tests in the JVM may change it.
        app.accounting.ui.mainCurrencyCode = "EUR"
        composeRule.activity.setContent {
            AppTheme { OpeningBalancesScreen(repo, onBack = {}, ensureRates = ensure) }
        }
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun typeInto(index: Int, text: String) {
        composeRule.onAllNodes(hasSetTextAction())[index].performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun openings(store: Store): List<ExpenseEntity> = runBlocking {
        db.expenseDao().getAll().filter { it.kind == TxKind.OPENING && it.store == store }
    }

    @Test
    fun eachCurrencyOfAnAccountHasItsOwnField() {
        both()
        showOpenings()
        composeRule.onNodeWithText("Synthetic both · EUR").assertIsDisplayed()
        composeRule.onNodeWithText("Synthetic both · USD").assertIsDisplayed()
        // Bank, Cash, and the two currencies of the account.
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(4)
    }

    @Test
    fun aForeignOpeningIsConvertedWithTheRateOfItsDateAndStoredPerCurrency() {
        seedEurRate()
        val store = both()
        var saved = false
        composeRule.activity.setContent {
            AppTheme { OpeningBalancesScreen(repo, onBack = { saved = true }, ensureRates = { _, _ -> true }) }
        }
        composeRule.waitForIdle()
        typeInto(3, "100")
        composeRule.waitUntilAtLeastOneExists(hasText("€93.71"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("1 USD = €0.9371 · $yesterdayText").assertIsDisplayed()
        composeRule.onNodeWithText(save).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { saved }

        val row = openings(store).single { it.currency == "USD" }
        assertEquals(10_000L, row.nativeCents)
        assertEquals(9_371L, row.amountCents)
        assertEquals(RateState.FINAL, row.rateState)
        val stored = runBlocking { repo.observeManualOpenings().first()[store]?.get("USD") }
        assertEquals(10_000L, stored?.first)
    }

    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    @Test
    fun withoutARateTheValueIsTypedAndStoredAsManual() {
        val store = both()
        var saved = false
        composeRule.activity.setContent {
            AppTheme { OpeningBalancesScreen(repo, onBack = { saved = true }, ensureRates = { _, _ -> false }) }
        }
        composeRule.waitForIdle()
        typeInto(3, "100")
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_rate_none, "EUR")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(save).assertIsNotEnabled()

        composeRule.onNode(hasText(inEuro) and hasClickAction()).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("95,00")
        composeRule.onNode(hasText(save) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.onNodeWithText(save).assertIsEnabled()
        composeRule.onNodeWithText(save).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { saved }

        val row = openings(store).single { it.currency == "USD" }
        assertEquals(10_000L, row.nativeCents)
        assertEquals(9_500L, row.amountCents)
        assertEquals(RateState.MANUAL, row.rateState)
    }

    @Test
    fun anAccountWithOneForeignCurrencyShowsItsCodeInTheHeader() {
        runBlocking { repo.addAccount("Synthetic dollar card").also { repo.setAccountCurrencies(it, listOf("USD")) } }
        showOpenings()
        composeRule.onNodeWithText("Synthetic dollar card · USD").assertIsDisplayed()
    }

    @Test
    fun aMainCurrencyOnlyAccountShowsNoNewElement() {
        showOpenings()
        composeRule.onAllNodes(hasText(inEuro)).assertCountEquals(0)
        composeRule.onAllNodes(hasText("· EUR")).assertCountEquals(0)
        composeRule.onNodeWithText(str(R.string.opening_help)).assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
        composeRule.onNodeWithText(save).assertIsEnabled()
    }

}
