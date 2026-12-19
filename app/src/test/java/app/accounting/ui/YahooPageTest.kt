package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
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
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The "Open on Yahoo Finance" row of the stock page, with a fake UriHandler. Synthetic tickers only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class YahooPageTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    private class FakeUriHandler : UriHandler {
        var opened: String? = null
        override fun openUri(uri: String) {
            opened = uri
        }
    }

    private val fake = FakeUriHandler()

    @After
    fun tearDown() {
        context.getSharedPreferences("market_symbols", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun show(ticker: String, asset: AssetClass) {
        composeRule.activity.setContent {
            CompositionLocalProvider(LocalUriHandler provides fake) {
                AppTheme {
                    StockTradesScreen(repo, ticker = ticker, asset = asset, marketPricesOn = false, onBack = {}, onOpenTrade = {})
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun tapYahooRow() {
        val label = composeRule.activity.getString(R.string.inv_open_yahoo)
        composeRule.onNode(hasText(label) and hasClickAction()).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun stockWithMarketPricesOffOpensTheDefaultSymbol() {
        show("AAA", AssetClass.STOCK)
        tapYahooRow()
        assertEquals("https://finance.yahoo.com/quote/AAA/", fake.opened)
    }

    @Test
    fun yahooRowSitsBelowRealizedGain() {
        runBlocking {
            repo.addTrade(LocalDate.of(2026, 1, 10), "AAA", TradeSide.BUY, 10.0, 100_000, "", Store.BANK)
            repo.addTrade(LocalDate.of(2026, 2, 10), "AAA", TradeSide.SELL, 4.0, 60_000, "", Store.BANK)
        }
        show("AAA", AssetClass.STOCK)
        val realized = composeRule.onNode(hasText(composeRule.activity.getString(R.string.inv_closed_realized))).fetchSemanticsNode().boundsInRoot.top
        val yahoo = composeRule.onNode(hasText(composeRule.activity.getString(R.string.inv_open_yahoo))).fetchSemanticsNode().boundsInRoot.top
        assertTrue("Yahoo row ($yahoo) must sit below Realized gain ($realized)", yahoo > realized)
    }

    @Test
    fun coinOpensTheCoinEurSymbol() {
        show("COIN", AssetClass.CRYPTO)
        tapYahooRow()
        assertEquals("https://finance.yahoo.com/quote/COIN-EUR/", fake.opened)
    }

    @Test
    fun userSymbolIsOpenedInsteadOfTheDefault() {
        MarketSymbols.set(context, "AAA", "AAA.MI")
        show("AAA", AssetClass.STOCK)
        tapYahooRow()
        assertEquals("https://finance.yahoo.com/quote/AAA.MI/", fake.opened)
    }
}
