package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.isSelectable
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ForeignAmount
import app.accounting.model.AssetClass
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * The stock page (tapping a holding or a closed position in Investments) on Robolectric, through the whole AppShell.
 * Synthetic trades only: AAA (two buys, one sale; one buy typed as "aaa "), BBB (one buy), CCC (bought and sold: closed).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class StockTradesTest {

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

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private fun seedTrades() = runBlocking {
        repo.addTrade(LocalDate.of(2026, 1, 10), "AAA", TradeSide.BUY, 10.0, 100_000, "", Store.BANK)
        repo.addTrade(LocalDate.of(2026, 2, 10), "aaa ", TradeSide.BUY, 5.0, 60_000, "", Store.BANK)
        repo.addTrade(LocalDate.of(2026, 3, 10), "AAA", TradeSide.SELL, 3.0, 45_000, "", Store.BANK)
        repo.addTrade(LocalDate.of(2026, 1, 15), "BBB", TradeSide.BUY, 2.0, 7_700, "", Store.BANK)
        repo.addTrade(LocalDate.of(2026, 1, 20), "CCC", TradeSide.BUY, 1.0, 5_000, "", Store.BANK)
        repo.addTrade(LocalDate.of(2026, 2, 20), "CCC", TradeSide.SELL, 1.0, 6_000, "", Store.BANK)
    }

    private fun show() {
        composeRule.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun openInvestments() {
        composeRule.onNode(hasText(str(R.string.inv_title)) and isSelectable()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_holdings)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** Holding or closed-position row of one ticker on the Investments tab. */
    private fun tapTicker(ticker: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(ticker) and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText(ticker) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun holdingOpensItsTradesOnly() {
        seedTrades()
        show()
        openInvestments()
        tapTicker("AAA")

        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_price_label, "€")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(100_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(60_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(45_000)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_price_label, "€")).assertIsDisplayed()
        composeRule.onAllNodes(hasText(formatCents(7_700))).assertCountEquals(0)

        back()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_holdings)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_holdings)).assertIsDisplayed()
    }

    @Test
    fun tradeOpensEditAndBackReturnsToStock() {
        seedTrades()
        show()
        openInvestments()
        tapTicker("AAA")

        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(45_000)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(45_000)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_title_edit)), timeoutMillis = 10_000)

        back()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_price_label, "€")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(100_000)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_price_label, "€")).assertIsDisplayed()
    }

    @Test
    fun closedPositionOpensItsTrades() {
        seedTrades()
        show()
        openInvestments()
        // Realized 1000 on cost 5000: +20.0%.
        val closedSupporting = str(R.string.inv_closed_realized) + " · " + formatPercent(20.0)
        composeRule.waitUntilAtLeastOneExists(hasText(closedSupporting), timeoutMillis = 10_000)
        composeRule.onNodeWithText(closedSupporting).performScrollTo().assertIsDisplayed()
        tapTicker("CCC")

        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_closed_realized)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(5_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatCents(6_000)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_closed_realized)).assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.inv_price_label, "€"))).assertCountEquals(0)
    }

    @Test
    fun holdingWithoutPriceShowsAveragePurchasePrice() {
        seedTrades()
        show()
        openInvestments()
        tapTicker("AAA")

        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_price_label, "€")), timeoutMillis = 10_000)
        // 160000 bought over 15 shares; 3 sold remove 32000, so 128000 over 12 shares is 10666.67, shown as 10667.
        composeRule.onNodeWithText(formatCents(10_667)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_price_average_note)).assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.inv_stock_no_price))).assertCountEquals(0)
        // No price, so no gain row.
        composeRule.onAllNodes(hasText(str(R.string.inv_unrealized_gain))).assertCountEquals(0)
    }

    @Test
    fun typedPriceShowsItsValueNotTheAverage() {
        seedTrades()
        runBlocking { repo.setPrice("AAA", 12_000, LocalDate.now()) }
        show()
        openInvestments()
        tapTicker("AAA")

        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_price_label, "€")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(12_000)).assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.inv_price_average_note))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(formatCents(10_667))).assertCountEquals(0)
        // 12 shares at 12000 against cost 128000: +16000 is +12.5%.
        composeRule.onNodeWithText(str(R.string.inv_unrealized_gain)).assertIsDisplayed()
        composeRule.onNodeWithText(formatSignedCents(16_000)).assertIsDisplayed()
        composeRule.onNodeWithText(formatPercent(12.5)).assertIsDisplayed()
    }

    @Test
    fun oneShareShowsSingularOnListAndPage() {
        runBlocking { repo.addTrade(LocalDate.of(2026, 4, 1), "DDD", TradeSide.BUY, 1.0, 5_000, "", Store.BANK) }
        show()
        openInvestments()

        // Exactly 1 share is "1 share" on the list row (no price, so no gain part).
        composeRule.waitUntilAtLeastOneExists(hasText("1 share"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("1 share").assertIsDisplayed()
        composeRule.onAllNodes(hasText("1 shares", substring = true)).assertCountEquals(0)

        tapTicker("DDD")
        val res = composeRule.activity.resources
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_price_label, "€")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(quantityString(res, R.plurals.inv_holding_base, 1.0, formatQuantity(1.0), formatCents(5_000))).assertIsDisplayed()
        composeRule.onNodeWithText(quantityString(res, R.plurals.inv_stock_trade_detail, 1.0, formatQuantity(1.0), formatCents(5_000)))
            .assertIsDisplayed()
        composeRule.onAllNodes(hasText("1 shares", substring = true)).assertCountEquals(0)
        // The average is the value of the price row, with its note under the label.
        composeRule.onAllNodes(hasText(formatCents(5_000))).onFirst().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_price_average_note)).assertIsDisplayed()
    }

    @Test
    fun holdingListShowsGainAmountAndPercent() {
        seedTrades()
        runBlocking { repo.setPrice("AAA", 12_000, LocalDate.now()) }
        show()
        openInvestments()

        val supporting = quantityString(composeRule.activity.resources, R.plurals.inv_shares_short, 12.0, formatQuantity(12.0)) +
            " · " + formatSignedCents(16_000) + " · " + formatPercent(12.5)
        composeRule.waitUntilAtLeastOneExists(hasText(supporting), timeoutMillis = 10_000)
        composeRule.onNodeWithText(supporting).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aDollarStockTradeShowsItsPricePerShareInDollars() {
        // 2 shares for 200 dollars, typed as 183 euro: 100 dollars per share, not 91.50 (the euro value) in dollars.
        runBlocking {
            repo.addTrade(LocalDate.of(2026, 1, 10), "AAA", TradeSide.BUY, 2.0, 18_300, "", Store.BANK, foreign = ForeignAmount("USD", 20_000, mainCents = 18_300))
        }
        composeRule.setContent {
            AppTheme { StockTradesScreen(repo, "AAA", AssetClass.STOCK, onBack = {}, onOpenTrade = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(20_000L, currency = "USD")), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(10_000L, currency = "USD") + " per share", substring = true).assertIsDisplayed()
        composeRule.onAllNodes(hasText(formatCents(9_150L, currency = "USD"), substring = true)).assertCountEquals(0)
    }
}
