package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.CurrencyEntity
import app.accounting.data.ForeignAmount
import app.accounting.data.RateEntity
import app.accounting.model.Store
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The Crypto cash page with one and with several currencies, and a missing rate. Synthetic data only; rates per USD: EUR 0.9. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w600dp-h1600dp")
@OptIn(ExperimentalTestApi::class)
class CryptoCashCurrenciesTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun str(id: Int): String = context.getString(id)
    private fun strf(id: Int, vararg args: Any): String = context.getString(id, *args)
    private val day = LocalDate.of(2031, 3, 10)
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    @Before
    fun setUp() {
        mainCurrencyCode = "EUR"
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = AccountingRepository(db)
    }

    @After
    fun tearDown() {
        mainCurrencyCode = "EUR"
        // Dispose the screen first, so no collector reads the database while it closes (waitsForDatabase also waits for its tasks).
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    /** The euro rate of the day before, so dollars convert; the rate is read already, so no request is made. */
    private fun seedEuroRate() = runBlocking {
        db.rateDao().upsertAll(listOf(RateEntity("EUR", day.minusDays(1), 0.9)))
        db.currencyDao().upsertAll(listOf(CurrencyEntity("EUR", main = false, ratesThrough = day)))
    }

    private fun show() {
        composeRule.setContent {
            AppTheme { CryptoCashScreen(repo, onBack = {}, onOpenTransfer = {}, onAddTransfer = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_transfers)), timeoutMillis = 10_000)
    }

    @Test
    fun severalCurrenciesShowTheTotalThenEachCurrencyWithItsFiguresAndTheMissingRate() {
        seedEuroRate()
        runBlocking {
            repo.addCryptoTransfer(day, 5_000, "euro in", Store.CASH)
            repo.addCryptoTransfer(day, 0, "dollars in", Store.CASH, foreign = ForeignAmount("USD", 10_000))
            // Yen with its euro value typed by hand: a rate for yen is not stored, so it is left out of the total.
            repo.addCryptoTransfer(day, 0, "yen in", Store.CASH, foreign = ForeignAmount("JPY", 500_000, mainCents = 3_000))
        }
        show()
        // Euro 50.00 + dollars 90.00 at the rate; the yen is named and not in the total.
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(14_000L, currency = "EUR")), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText(strf(R.string.cur_no_rate, "JPY")), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(10_000L, currency = "USD")), timeoutMillis = 10_000)
    }

    @Test
    fun theMainCurrencySectionComesFirstThenTheOthersByCode() {
        seedEuroRate()
        runBlocking {
            repo.addCryptoTransfer(day, 5_000, "euro in", Store.CASH)
            repo.addCryptoTransfer(day, 0, "dollars in", Store.CASH, foreign = ForeignAmount("USD", 10_000))
            repo.addCryptoTransfer(day, 0, "yen in", Store.CASH, foreign = ForeignAmount("JPY", 500_000, mainCents = 3_000))
        }
        show()
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(14_000L, currency = "EUR")), timeoutMillis = 10_000)
        fun top(code: String) = composeRule.onAllNodesWithText(code).fetchSemanticsNodes().first().positionInRoot.y
        // The section headers are the codes: EUR (main), then JPY, then USD.
        assertTrue(top("EUR") < top("JPY"))
        assertTrue(top("JPY") < top("USD"))
    }

    @Test
    fun aSingleDollarCashIsShownInDollars() {
        seedEuroRate()
        runBlocking { repo.addCryptoTransfer(day, 0, "dollars in", Store.CASH, foreign = ForeignAmount("USD", 10_000)) }
        show()
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(10_000L, currency = "USD")), timeoutMillis = 10_000)
        assertEquals(0, composeRule.onAllNodesWithText(strf(R.string.cur_no_rate, "JPY")).fetchSemanticsNodes().size)
    }

    @Test
    fun aDollarDepositIsNamedByItsOwnAmountAndShowsItsEuroValue() {
        seedEuroRate()
        runBlocking { repo.addCryptoTransfer(day, 0, "dollars in", Store.CASH, foreign = ForeignAmount("USD", 10_000)) }
        show()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_deposit), substring = true), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText(formatSignedCents(10_000L, currency = "USD"), substring = true), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText(strf(R.string.cur_approx, formatCents(9_000L)), substring = true), timeoutMillis = 10_000)
    }
}

/** A small phone with three currencies: the transfers stay reachable and the add button stays on screen. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w320dp-h640dp")
@OptIn(ExperimentalTestApi::class)
class CryptoCashSmallScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun str(id: Int): String = context.getString(id)
    private val day = LocalDate.of(2031, 3, 10)
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository

    @Before
    fun setUp() {
        mainCurrencyCode = "EUR"
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = AccountingRepository(db)
    }

    @After
    fun tearDown() {
        mainCurrencyCode = "EUR"
        // Dispose the screen first, so no collector reads the database while it closes (waitsForDatabase also waits for its tasks).
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    @Test
    fun theOldestTransferIsReachedWithThreeCurrencies() {
        runBlocking {
            db.rateDao().upsertAll(listOf(RateEntity("EUR", day.minusDays(1), 0.9)))
            db.currencyDao().upsertAll(listOf(CurrencyEntity("EUR", main = false, ratesThrough = day)))
            repo.addCryptoTransfer(day.minusDays(60), 7_000, "oldest in", Store.CASH)
            for (i in 1..12) repo.addCryptoTransfer(day.minusDays(i.toLong()), 1_000, "euro $i", Store.CASH)
            repo.addCryptoTransfer(day, 0, "dollars in", Store.CASH, foreign = ForeignAmount("USD", 10_000))
            repo.addCryptoTransfer(day, 0, "yen in", Store.CASH, foreign = ForeignAmount("JPY", 500_000, mainCents = 3_000))
        }
        composeRule.setContent {
            AppTheme { CryptoCashScreen(repo, onBack = {}, onOpenTransfer = {}, onAddTransfer = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_add_transfer)), timeoutMillis = 10_000)
        // The list is lazy: scroll the list itself to the oldest row.
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("oldest in"))
        composeRule.onNodeWithText("oldest in").assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_crypto_add_transfer)).assertIsDisplayed()
    }
}
