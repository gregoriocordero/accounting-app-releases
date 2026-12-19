package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.market.MarketSymbols
import app.accounting.model.AssetClass
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Market prices on the Investments tab and the coin or stock page, with a fake fetch. Synthetic data only:
 * the stock "AAA" and the coin "Alphacoin" (its symbol is "ALPHACOIN-EUR").
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class MarketPricesTest {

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

    /** Records each call and answers from [answers] (symbol to EUR cents, null for no price). */
    private class FakeFetch(var answers: Map<String, Long?>) {
        val calls = mutableListOf<Set<String>>()

        suspend fun fetch(symbols: Collection<String>): Map<String, Long?> {
            calls += symbols.toSet()
            return symbols.associateWith { answers[it] }
        }
    }

    @After
    fun tearDown() {
        // Dispose the screen first, so no collector reads the database while it closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        MarketSymbols.set(context, "AAA", null)
        MarketSymbols.set(context, "Alphacoin", null)
        MarketPricesSetting.set(context, false)
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private fun seedHoldings() {
        runBlocking {
            repo.addTrade(LocalDate.of(2026, 1, 10), "AAA", TradeSide.BUY, 3.0, 10_000, "", Store.BANK)
            repo.addCryptoTrade(LocalDate.of(2026, 1, 12), "Alphacoin", TradeSide.BUY, 0.5, 40_000, "")
        }
    }

    /** The whole app on Home, with the setting and the fake fetch. */
    private fun show(fake: FakeFetch, on: Boolean) {
        MarketPricesSetting.set(context, on)
        composeRule.setContent { AppTheme { AppShell(repo, fetchPrices = { symbols -> fake.fetch(symbols) }) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** Taps the Investments bottom tab (the tab label is selectable; the Home row is not). */
    private fun openInvestments() {
        composeRule.onNode(hasText(str(R.string.inv_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
    }

    private fun openHome() {
        composeRule.onNode(hasText(str(R.string.tab_home)) and isSelectable()).performClick()
        composeRule.waitForIdle()
    }

    /** A swipe on the bottom bar: finger left is the next tab. */
    private fun swipeBar(left: Boolean) {
        composeRule.onNodeWithTag("bottom-tabs").performTouchInput {
            val y = centerY
            val from = if (left) Offset(width - 16f, y) else Offset(16f, y)
            val to = if (left) Offset(16f, y) else Offset(width - 16f, y)
            swipe(from, to)
        }
        composeRule.waitForIdle()
    }


    private fun awaitHoldings() {
        composeRule.waitUntilAtLeastOneExists(hasText("AAA"), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    @Test
    fun settingOffHasNoRefreshButtonAndNeverFetches() {
        seedHoldings()
        val fake = FakeFetch(mapOf("AAA" to 4_500L))
        show(fake, on = false)
        openInvestments()
        awaitHoldings()
        composeRule.onAllNodesWithContentDescription(str(R.string.inv_refresh_prices)).assertCountEquals(0)
        composeRule.waitForIdle()
        assertEquals(0, fake.calls.size)
    }

    @Test
    fun settingOnFetchesOnEntrySavesPricesAndShowsMissingTickers() {
        seedHoldings()
        val fake = FakeFetch(mapOf("AAA" to 4_500L, "ALPHACOIN-EUR" to null))
        show(fake, on = true)
        openInvestments()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_missing, "Alphacoin")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_prices_missing, "Alphacoin")).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(str(R.string.inv_refresh_prices)).assertIsDisplayed()
        assertEquals(listOf(setOf("AAA", "ALPHACOIN-EUR")), fake.calls)
        val aaa = runBlocking { repo.observeHoldings().first() }.single { it.ticker == "AAA" }
        assertEquals(4_500L, aaa.priceCents)
    }

    @Test
    fun openingAStockPageAndBackDoesNotFetchAgain() {
        seedHoldings()
        val fake = FakeFetch(mapOf("AAA" to 4_500L, "ALPHACOIN-EUR" to null))
        show(fake, on = true)
        openInvestments()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_missing, "Alphacoin")), timeoutMillis = 10_000)
        composeRule.onNode(hasText("AAA") and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_price_label, "€")), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        awaitHoldings()
        // The status line that was shown before the stock page is still there, and nothing fetched again.
        composeRule.onNodeWithText(str(R.string.inv_prices_missing, "Alphacoin")).assertIsDisplayed()
        assertEquals(1, fake.calls.size)
    }

    @Test
    fun updatedStatusSurvivesOpeningAStockPageAndBack() {
        seedHoldings()
        val fake = FakeFetch(mapOf("AAA" to 4_500L, "ALPHACOIN-EUR" to 30_000L))
        show(fake, on = true)
        openInvestments()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_updated)), timeoutMillis = 10_000)
        composeRule.onNode(hasText("AAA") and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_price_label, "€")), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        awaitHoldings()
        composeRule.onNodeWithText(str(R.string.inv_prices_updated)).assertIsDisplayed()
        assertEquals(1, fake.calls.size)
    }

    /** A price found for a ticker takes it off the Missing list; the last one left means Updated. */
    @Test
    fun withoutTickerDropsOnlyThatTickerAndItsAsset() {
        val both = PriceStatus.Missing(listOf("AAA" to AssetClass.STOCK, "AAA" to AssetClass.CRYPTO))
        assertEquals(PriceStatus.Missing(listOf("AAA" to AssetClass.CRYPTO)), both.withoutTicker("AAA", AssetClass.STOCK))
        assertEquals(PriceStatus.Updated, PriceStatus.Missing(listOf("AAA" to AssetClass.STOCK)).withoutTicker("AAA", AssetClass.STOCK))
        assertEquals(both, both.withoutTicker("BBB", AssetClass.STOCK))
        assertEquals(PriceStatus.Updated, PriceStatus.Updated.withoutTicker("AAA", AssetClass.STOCK))
        assertEquals(null, null.withoutTicker("AAA", AssetClass.STOCK))
    }

    @Test
    fun leavingTheTabAndComingBackFetchesAgain() {
        seedHoldings()
        val fake = FakeFetch(mapOf("AAA" to 4_500L, "ALPHACOIN-EUR" to null))
        show(fake, on = true)
        openInvestments()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_missing, "Alphacoin")), timeoutMillis = 10_000)
        openHome()
        composeRule.waitForIdle()
        assertEquals(1, fake.calls.size)
        openInvestments()
        composeRule.waitUntil(timeoutMillis = 10_000) { fake.calls.size == 2 }
        composeRule.waitForIdle()
        assertEquals(2, fake.calls.size)
    }

    @Test
    fun swipingIntoInvestmentsFetchesOnceWhileTheTabSlidesIn() {
        seedHoldings()
        val fake = FakeFetch(mapOf("AAA" to 4_500L, "ALPHACOIN-EUR" to null))
        show(fake, on = true)
        // Home to Investments by four swipes to the left (Summary, Trends, Activity, Investments): one entry.
        repeat(4) { swipeBar(left = true) }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_missing, "Alphacoin")), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        assertEquals(listOf(setOf("AAA", "ALPHACOIN-EUR")), fake.calls)
        // Leaving by a swipe and coming back is a new entry: one more fetch, and none while the page slides.
        swipeBar(left = false)
        composeRule.waitForIdle()
        assertEquals(1, fake.calls.size)
        swipeBar(left = true)
        composeRule.waitUntil(timeoutMillis = 10_000) { fake.calls.size == 2 }
        composeRule.waitForIdle()
        assertEquals(2, fake.calls.size)
    }

    @Test
    fun userSymbolReplacesTheDefaultSymbol() {
        seedHoldings()
        MarketSymbols.set(context, "AAA", "ABC.DE")
        val fake = FakeFetch(mapOf("ABC.DE" to 4_500L, "ALPHACOIN-EUR" to 30_000L))
        show(fake, on = true)
        openInvestments()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_updated)), timeoutMillis = 10_000)
        assertEquals(listOf(setOf("ABC.DE", "ALPHACOIN-EUR")), fake.calls)
    }

    @Test
    fun refreshButtonFetchesAgain() {
        seedHoldings()
        val fake = FakeFetch(mapOf("AAA" to 4_500L, "ALPHACOIN-EUR" to null))
        show(fake, on = true)
        openInvestments()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_missing, "Alphacoin")), timeoutMillis = 10_000)
        fake.answers = mapOf("AAA" to 4_500L, "ALPHACOIN-EUR" to 30_000L)
        composeRule.onNodeWithContentDescription(str(R.string.inv_refresh_prices)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_updated)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        assertEquals(2, fake.calls.size)
        val coin = runBlocking { repo.observeHoldings(AssetClass.CRYPTO).first() }.single()
        assertEquals(30_000L, coin.priceCents)
    }

    @Test
    fun stockPageShowsMarketSymbolRowOnlyWhenOn() {
        seedHoldings()
        composeRule.setContent {
            AppTheme {
                StockTradesScreen(repo, "AAA", AssetClass.STOCK, onBack = {}, onOpenTrade = {}, marketPricesOn = true)
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_market_symbol)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_market_symbol)).assertIsDisplayed()
    }

    @Test
    fun stockPageHidesMarketSymbolRowWhenOff() {
        seedHoldings()
        composeRule.setContent {
            AppTheme {
                StockTradesScreen(repo, "AAA", AssetClass.STOCK, onBack = {}, onOpenTrade = {}, marketPricesOn = false)
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_price_label, "€")), timeoutMillis = 10_000)
        composeRule.onAllNodesWithText(str(R.string.inv_market_symbol)).assertCountEquals(0)
    }

    /**
     * The status line opens the list of tickers without a price; Cancel closes it and nothing is fetched again.
     * The search dialog (a text field inside a dialog) is not opened here: under Robolectric a dialog with a text
     * field never goes idle, so it is checked on the emulator.
     */
    @Test
    fun missingPriceStatusOpensTheListOfTickersWithoutFetching() {
        seedHoldings()
        val fake = FakeFetch(mapOf("AAA" to 4_500L, "ALPHACOIN-EUR" to null))
        show(fake, on = true)
        openInvestments()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_missing, "Alphacoin")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_prices_missing, "Alphacoin")).performClick()
        composeRule.waitUntilAtLeastOneExists(hasTestTag("missing-price"), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_prices_not_found)).assertIsDisplayed()
        composeRule.onNodeWithTag("missing-price").assertTextEquals("Alphacoin")
        composeRule.onNodeWithText(str(R.string.inv_cancel)).performClick()
        composeRule.onAllNodesWithTag("missing-price").assertCountEquals(0)
        assertEquals(1, fake.calls.size)
    }

    /** The missing-prices status is a card that says it can be tapped; a tap on the card opens the list of tickers. */
    @Test
    fun missingPricesCardSaysItCanBeTapped() {
        seedHoldings()
        val fake = FakeFetch(mapOf("AAA" to 4_500L, "ALPHACOIN-EUR" to null))
        show(fake, on = true)
        openInvestments()
        composeRule.waitUntilAtLeastOneExists(hasTestTag("price-status"), timeoutMillis = 10_000)
        composeRule.onNodeWithTag("price-status").assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_prices_missing, "Alphacoin")).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_prices_missing_action)).assertIsDisplayed()
        composeRule.onNodeWithTag("price-status").performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_not_found)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_prices_not_found)).assertIsDisplayed()
    }

    /** Saving a symbol prices it at once: a found price is stored for the ticker, a missing one stores nothing. */
    @Test
    fun refreshOnePriceStoresFoundPriceAndNothingForMissing() = runBlocking {
        repo.addTrade(LocalDate.of(2026, 2, 1), "BBB", TradeSide.BUY, 1.0, 5_000, "", Store.BANK)
        repo.addTrade(LocalDate.of(2026, 2, 1), "CCC", TradeSide.BUY, 1.0, 5_000, "", Store.BANK)
        val fake = FakeFetch(mapOf("BBB-SYM" to 1_234L, "CCC-SYM" to null))
        assertTrue(refreshOnePrice(repo, "BBB", "BBB-SYM") { fake.fetch(it) })
        assertFalse(refreshOnePrice(repo, "CCC", "CCC-SYM") { fake.fetch(it) })
        assertEquals(listOf(setOf("BBB-SYM"), setOf("CCC-SYM")), fake.calls)
        val holdings = repo.observeHoldings().first()
        assertEquals(1_234L, holdings.first { it.ticker.equals("BBB", ignoreCase = true) }.priceCents)
        assertEquals(null, holdings.first { it.ticker.equals("CCC", ignoreCase = true) }.priceCents)
    }
}
