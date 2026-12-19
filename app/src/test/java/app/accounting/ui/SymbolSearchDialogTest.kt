package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.market.MarketSymbols
import app.accounting.market.SymbolMatch
import app.accounting.model.AssetClass
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * The symbol search dialogs: Investments' "No price for" list and its search, and the stock page's
 * "Search Yahoo Finance". Robolectric. Synthetic data only: the stock "AAA", with the Yahoo hits "AAA.MI" and
 * "AAA.L". Fakes stand in for Yahoo Finance.
 *
 * The screen is 320 dp wide on purpose. An AlertDialog with a text field never goes idle in a window wider than
 * 320 dp (`config_prefDialogWidth`): the default platform-width dialog is measured again and again, so
 * `waitForIdle` fails with "Compose did not get idle". At 320 dp or less it idles at once. The looper mode is not
 * the cause: LEGACY only trades that for a lock deadlock between Room's thread and the looper.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class SymbolSearchDialogTest {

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

    private val alpha = listOf(
        SymbolMatch("AAA.MI", "Alpha Fund", "Milan", "ETF"),
        SymbolMatch("AAA.L", "Alpha Fund", "London", "ETF"),
    )

    /** Records each call; answers from [answers] (symbol to EUR cents, null or absent for no price). */
    private class FakeFetch(val answers: Map<String, Long?>) {
        val calls = mutableListOf<Set<String>>()

        suspend fun fetch(symbols: Collection<String>): Map<String, Long?> {
            calls += symbols.toSet()
            return symbols.associateWith { answers[it] }
        }
    }

    /** Records each query; answers [result] (null means the search failed). */
    private class FakeSearch(val result: List<SymbolMatch>?) {
        val queries = mutableListOf<String>()

        suspend fun search(query: String, crypto: Boolean): List<SymbolMatch>? {
            queries += query
            return result
        }
    }

    @After
    fun tearDown() {
        // Dispose the screen first, so no collector reads the database while it closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        MarketSymbols.set(context, "AAA", null)
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private fun seedAaa() {
        runBlocking { repo.addTrade(LocalDate.of(2026, 1, 10), "AAA", TradeSide.BUY, 3.0, 10_000, "", Store.BANK) }
    }

    private fun dialogFieldText(): String? =
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun dialogButton(text: String) = composeRule.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun showInvestments(fetch: FakeFetch, search: FakeSearch) {
        composeRule.activity.setContent {
            AppTheme {
                InvestmentsScreen(
                    repository = repo,
                    onAddTrade = {},
                    onOpenTrade = {},
                    onOpenStock = {},
                    onOpenOther = {},
                    section = InvestmentsSection.STOCKS,
                    onSection = {},
                    marketPricesOn = true,
                    fetchOnEntry = true,
                    fetchPrices = { fetch.fetch(it) },
                    search = { query, crypto -> search.search(query, crypto) },
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_missing, "AAA")), timeoutMillis = 10_000)
    }

    /** Investments: the status line lists AAA, the list opens, and AAA's search dialog is open. */
    private fun openSearchForAaa() {
        composeRule.onNodeWithText(str(R.string.inv_prices_missing, "AAA")).performClick()
        composeRule.onNodeWithText(str(R.string.inv_prices_not_found)).assertIsDisplayed()
        composeRule.onNodeWithTag("missing-price").performClick()
        composeRule.onNodeWithText(str(R.string.inv_search_symbol_title, "AAA")).assertIsDisplayed()
    }

    @Test
    fun missingPriceSearchPickRefetchesWithTheChosenSymbol() {
        seedAaa()
        val fetch = FakeFetch(mapOf("AAA.MI" to 4_500L))
        val search = FakeSearch(alpha)
        showInvestments(fetch, search)
        openSearchForAaa()
        assertEquals("AAA", dialogFieldText())
        dialogButton(str(R.string.inv_search)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasTestTag("symbol-search-result"), timeoutMillis = 10_000)
        composeRule.onAllNodesWithTag("symbol-search-result").assertCountEquals(2)
        composeRule.onNode(hasTestTag("symbol-search-result") and hasText("AAA.MI", substring = true)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { fetch.calls.size == 2 }
        assertEquals(listOf("AAA"), search.queries)
        assertEquals("AAA.MI", MarketSymbols.symbolFor(context, "AAA", AssetClass.STOCK))
        assertEquals(setOf("AAA.MI"), fetch.calls.last())
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_prices_updated)), timeoutMillis = 10_000)
        composeRule.onAllNodesWithText(str(R.string.inv_prices_missing, "AAA")).assertCountEquals(0)
    }

    @Test
    fun searchWithNoHitsShowsNothingFound() {
        seedAaa()
        showInvestments(FakeFetch(emptyMap()), FakeSearch(emptyList()))
        openSearchForAaa()
        dialogButton(str(R.string.inv_search)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_search_nothing)), timeoutMillis = 10_000)
        composeRule.onAllNodesWithTag("symbol-search-result").assertCountEquals(0)
    }

    @Test
    fun searchReturningNullShowsSearchFailed() {
        seedAaa()
        showInvestments(FakeFetch(emptyMap()), FakeSearch(null))
        openSearchForAaa()
        dialogButton(str(R.string.inv_search)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_search_failed)), timeoutMillis = 10_000)
    }

    /** The stock page of AAA, with the Market symbol row (Market prices on). */
    private fun showStockPage(fetch: FakeFetch, search: FakeSearch) {
        composeRule.activity.setContent {
            AppTheme {
                StockTradesScreen(
                    repository = repo,
                    ticker = "AAA",
                    onBack = {},
                    onOpenTrade = {},
                    marketPricesOn = true,
                    search = { query, crypto -> search.search(query, crypto) },
                    fetchPrices = { fetch.fetch(it) },
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_market_symbol)) and hasClickAction(), timeoutMillis = 10_000)
    }

    private fun aaaHolding() = runBlocking { repo.observeHoldings().first().single { it.ticker == "AAA" } }

    @Test
    fun stockPageSearchYahooPicksSymbolAndStoresThePrice() {
        seedAaa()
        val fetch = FakeFetch(mapOf("AAA.MI" to 4_500L))
        showStockPage(fetch, FakeSearch(alpha))
        composeRule.onNodeWithText(str(R.string.inv_market_symbol)).performClick()
        composeRule.onNodeWithText(str(R.string.inv_market_symbol_title, "AAA")).assertIsDisplayed()
        dialogButton(str(R.string.inv_search_yahoo)).performClick()
        composeRule.onNodeWithText(str(R.string.inv_search_symbol_title, "AAA")).assertIsDisplayed()
        dialogButton(str(R.string.inv_search)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasTestTag("symbol-search-result"), timeoutMillis = 10_000)
        composeRule.onNode(hasTestTag("symbol-search-result") and hasText("AAA.MI", substring = true)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { aaaHolding().priceCents == 4_500L }
        assertEquals("AAA.MI", MarketSymbols.symbolFor(context, "AAA", AssetClass.STOCK))
        assertEquals(setOf("AAA.MI"), fetch.calls.last())
    }

    @Test
    fun stockPageUnknownSymbolShowsNoPriceFound() {
        seedAaa()
        val fetch = FakeFetch(emptyMap())
        showStockPage(fetch, FakeSearch(emptyList()))
        composeRule.onNodeWithText(str(R.string.inv_market_symbol)).performClick()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("AAA.NOPE")
        dialogButton(str(R.string.inv_save)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_symbol_no_price)), timeoutMillis = 10_000)
        assertEquals(setOf("AAA.NOPE"), fetch.calls.last())
        assertTrue(runBlocking { repo.observeHoldings().first() }.single { it.ticker == "AAA" }.priceCents == null)
    }
}
