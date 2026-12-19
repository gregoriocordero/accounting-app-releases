package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.ForeignAmount
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.AssetClass
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * The crypto section of Investments and the coin page (StockTradesScreen with CRYPTO) on Robolectric.
 * Synthetic data only: the coin "Alphacoin", the stock "AAA", the bank row "Bonifico Kraken".
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CryptoSectionTest {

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

    @After
    fun tearDown() {
        // Dispose the app first, so no collector reads the database while it closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private fun show() {
        composeRule.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun openInvestments() {
        composeRule.onNode(hasText(str(R.string.inv_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
    }

    /** The crypto section is on its own sub-tab: select it before looking for its rows. */
    private fun openCryptoSection() {
        openInvestments()
        composeRule.onNode(sectionTab(str(R.string.inv_section_crypto))).performClick()
        composeRule.waitForIdle()
    }

    /** The Stocks | Crypto chips must stay inside the 24 dp page margin on a 360 dp phone, in both states. */
    @Test
    fun sectionChipsStayInsideTheMarginOnNarrowPhone() {
        val marginPx = 24 * composeRule.activity.resources.displayMetrics.density
        val section = mutableStateOf(InvestmentsSection.STOCKS)
        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(360.dp).fillMaxHeight()) {
                    InvestmentsScreen(
                        repo,
                        onAddTrade = {},
                        onOpenTrade = {},
                        onOpenStock = {},
                        onOpenOther = {},
                        section = section.value,
                        onSection = { section.value = it },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        listOf(InvestmentsSection.STOCKS, InvestmentsSection.CRYPTO).forEach { selected ->
            section.value = selected
            composeRule.waitForIdle()
            val rootRight = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.right
            val cryptoRight = composeRule.onNode(hasText(str(R.string.inv_section_crypto)) and isSelectable())
                .fetchSemanticsNode().boundsInRoot.right
            assertTrue("Crypto chip ends at $cryptoRight, page right edge $rootRight, selected $selected", cryptoRight <= rootRight - marginPx)
        }
    }

    private fun transfer(day: Int, description: String, cents: Long) = ExpenseEntity(
        date = LocalDate.of(2026, 3, day),
        amountCents = cents,
        description = description,
        categoryId = null,
        store = Store.BANK,
        method = PaymentMethod.DIRECT,
        source = Source.MANUAL,
        sourceRef = null,
        kind = TxKind.TRANSFER,
    )

    @Test
    fun emptyDatabaseShowsCryptoSectionWithZeroCash() {
        show()
        openCryptoSection()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_cash)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_crypto_hero)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_crypto_cash)).performScrollTo().assertIsDisplayed()
        // The hero, the Invested stat and the cash row all show zero.
        composeRule.onAllNodesWithText(formatCents(0)).assertCountEquals(3)
    }

    @Test
    fun cryptoCoinAndCashAppearSeparatelyFromStocks() {
        runBlocking {
            repo.addCryptoTransfer(LocalDate.of(2026, 1, 5), 100_000, "", Store.BANK)
            repo.addCryptoTrade(LocalDate.of(2026, 1, 10), "Alphacoin", TradeSide.BUY, 0.5, 40_000, "")
            repo.addTrade(LocalDate.of(2026, 1, 12), "AAA", TradeSide.BUY, 10.0, 50_000, "", Store.BANK)
        }
        show()
        openInvestments()
        // The stock holding keeps its own row on the Stocks sub-tab, and the coin is not there.
        composeRule.waitUntilAtLeastOneExists(hasText("AAA") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText("Alphacoin")).assertCountEquals(0)
        composeRule.onNode(sectionTab(str(R.string.inv_section_crypto))).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText("Alphacoin"), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText("Alphacoin")).assertCountEquals(1)
        composeRule.onNodeWithText("Alphacoin").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(hasText(formatCents(60_000))).assertCountEquals(1)
        composeRule.onAllNodes(hasText(formatCents(100_000))).assertCountEquals(1)
        composeRule.onAllNodes(hasText("AAA") and hasClickAction()).assertCountEquals(0)
    }

    @Test
    fun bankRowToKrakenIsOtherInvestmentsUntilCryptoDataExists() {
        runBlocking { repo.addExpense(transfer(10, "Bonifico Kraken", -5_000L)) }
        show()
        openInvestments()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_other_title)), timeoutMillis = 10_000)
        // The Other investments row reads "Crypto" like the Crypto sub-tab: match the row by its click action.
        composeRule.onAllNodes(hasText(str(R.string.inv_other_crypto)) and !isTabRole).assertCountEquals(1)
        composeRule.onNodeWithText(str(R.string.inv_other_detail, formatCents(5_000L), formatCents(0L)))
            .performScrollTo()
            .assertIsDisplayed()

        runBlocking { repo.addCryptoTransfer(LocalDate.of(2026, 3, 11), 5_000L, "", Store.BANK) }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(str(R.string.inv_other_crypto)) and !isTabRole).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onAllNodesWithText(str(R.string.inv_other_detail, formatCents(5_000L), formatCents(0L)))
            .assertCountEquals(0)
    }

    @Test
    fun cryptoSummaryAndTradesListLikeStocks() {
        runBlocking {
            repo.addCryptoTransfer(LocalDate.of(2026, 1, 5), 200_000, "", Store.BANK)
            repo.addCryptoTrade(LocalDate.of(2026, 1, 10), "Alphacoin", TradeSide.BUY, 0.05, 120_000, "")
            repo.addCryptoTrade(LocalDate.of(2026, 2, 1), "Betacoin", TradeSide.BUY, 10.0, 40_000, "")
            repo.addCryptoTrade(LocalDate.of(2026, 2, 15), "Betacoin", TradeSide.SELL, 10.0, 46_000, "")
            repo.setPrice("Alphacoin", 2_600_000, LocalDate.of(2026, 3, 1))
        }
        show()
        openCryptoSection()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_hero)), timeoutMillis = 10_000)

        // Hero: coins 1,300.00 (priced) + cash 860.00.
        val percent = 10_000 * 100.0 / 120_000
        composeRule.onNodeWithText(formatCents(216_000)).assertIsDisplayed()
        // Stats under the hero: a caption over its value each.
        composeRule.onAllNodesWithText(str(R.string.inv_hero_invested)).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText(formatCents(120_000)).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText(str(R.string.inv_unrealized)).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText(formatSignedCents(10_000) + " · " + formatPercent(percent)).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText(str(R.string.inv_realized_label)).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText(formatSignedCents(6_000)).onFirst().assertIsDisplayed()
        // Coin list row: 0.05 coins at 2600000 is 130000 against cost 120000: +10000, +8.3%.
        composeRule.onNodeWithText(quantityString(composeRule.activity.resources, R.plurals.inv_coins_short, 0.05, formatQuantity(0.05)) + " · " + formatSignedCents(10_000) + " · " + formatPercent(percent))
            .performScrollTo().assertIsDisplayed()

        // Sections: the trades, newest first, each a row that opens the trade.
        composeRule.onNodeWithText(str(R.string.inv_trades)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.inv_trade_label, str(R.string.inv_sell), "Betacoin")) and hasClickAction())
            .assertCountEquals(1)
        composeRule.onAllNodes(hasText(str(R.string.inv_trade_label, str(R.string.inv_buy), "Alphacoin")) and hasClickAction())
            .assertCountEquals(1)
        composeRule.onAllNodes(hasText(str(R.string.inv_trade_label, str(R.string.inv_buy), "Betacoin")) and hasClickAction())
            .assertCountEquals(1)
        composeRule.onNode(hasText(str(R.string.inv_trade_label, str(R.string.inv_buy), "Alphacoin")) and hasClickAction())
            .performScrollTo()
            .performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_coin)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_coin)).assertIsDisplayed()
    }

    @Test
    fun aDollarCoinTradeShowsItsPricePerCoinInDollars() {
        // 0.5 coins for 100 dollars, typed as 90 euro: 200 dollars per coin, not the euro value.
        runBlocking {
            repo.addCryptoTrade(LocalDate.of(2026, 1, 10), "Alphacoin", TradeSide.BUY, 0.5, 9_000, "", foreign = ForeignAmount("USD", 10_000, mainCents = 9_000))
        }
        composeRule.setContent {
            AppTheme {
                StockTradesScreen(repo, "Alphacoin", AssetClass.CRYPTO, onBack = {}, onOpenTrade = {}, onAddTrade = {})
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(10_000L, currency = "USD"), substring = true), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(20_000L, currency = "USD"), substring = true).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText(formatCents(40_000L), substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun aDollarCoinTradeInTheInvestmentsListShowsItsPricePerCoinInDollars() {
        // 0.5 coins for 100 dollars, typed as 93 euro: 200 dollars per coin, not 186 (the euro value) in dollars.
        runBlocking {
            repo.addCryptoTrade(LocalDate.of(2026, 1, 10), "Alphacoin", TradeSide.BUY, 0.5, 9_300, "", foreign = ForeignAmount("USD", 10_000, mainCents = 9_300))
        }
        show()
        openCryptoSection()
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(20_000L, currency = "USD") + " per coin", substring = true), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(20_000L, currency = "USD") + " per coin", substring = true).performScrollTo().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText(formatCents(18_600L, currency = "USD"), substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun coinPageListsTradesAndAddsTrade() {
        runBlocking {
            repo.addCryptoTrade(LocalDate.of(2026, 1, 10), "Alphacoin", TradeSide.BUY, 0.5, 40_000, "")
        }
        var clicked = false
        composeRule.setContent {
            AppTheme {
                StockTradesScreen(
                    repo,
                    "Alphacoin",
                    AssetClass.CRYPTO,
                    onBack = {},
                    onOpenTrade = {},
                    onAddTrade = { clicked = true },
                )
            }
        }
        val detail = quantityString(composeRule.activity.resources, R.plurals.inv_crypto_trade_detail, 0.5, formatQuantity(0.5), formatCents(80_000))
        composeRule.waitUntilAtLeastOneExists(hasText(detail), timeoutMillis = 10_000)
        composeRule.onNodeWithText(detail).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_buy)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).performClick()
        composeRule.waitForIdle()
        assertTrue(clicked)
    }

    @Test
    fun coinWithoutPriceShowsAveragePurchasePrice() {
        runBlocking {
            repo.addCryptoTrade(LocalDate.of(2026, 1, 10), "Alphacoin", TradeSide.BUY, 0.5, 40_000, "")
        }
        composeRule.setContent {
            AppTheme {
                StockTradesScreen(
                    repo,
                    "Alphacoin",
                    AssetClass.CRYPTO,
                    onBack = {},
                    onOpenTrade = {},
                    onAddTrade = {},
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_price_label, "€")), timeoutMillis = 10_000)
        // 40000 for 0.5 coins: 80000 per coin.
        composeRule.onNodeWithText(formatCents(80_000)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_price_average_note)).assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.inv_stock_no_price))).assertCountEquals(0)
    }

    @Test
    fun coinWithOneUnitShowsSingular() {
        runBlocking {
            repo.addCryptoTrade(LocalDate.of(2026, 1, 10), "Alphacoin", TradeSide.BUY, 1.0, 40_000, "")
        }
        composeRule.setContent {
            AppTheme {
                StockTradesScreen(
                    repo,
                    "Alphacoin",
                    AssetClass.CRYPTO,
                    onBack = {},
                    onOpenTrade = {},
                    onAddTrade = {},
                )
            }
        }
        val res = composeRule.activity.resources
        val detail = quantityString(res, R.plurals.inv_crypto_trade_detail, 1.0, formatQuantity(1.0), formatCents(40_000))
        composeRule.waitUntilAtLeastOneExists(hasText(detail), timeoutMillis = 10_000)
        composeRule.onNodeWithText(detail).assertIsDisplayed()
        composeRule.onNodeWithText(quantityString(res, R.plurals.inv_crypto_holding_base, 1.0, formatQuantity(1.0), formatCents(40_000)))
            .assertIsDisplayed()
        // Exactly 1 coin is singular: no "1 coins" anywhere.
        composeRule.onAllNodes(hasText("1 coins", substring = true)).assertCountEquals(0)
    }
}
