package app.accounting.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.isSelectable
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.AccountingApp
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.data.ExpenseEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The Add trade button stays visible at the bottom of Investments, even with many trades. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class InvestmentsScreenTest {

    companion object {
        init {
            app.accounting.update.UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>().waitsForDatabase()

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    // Under 480 dp the Add trade button scrolls with the list, so this test needs a normal phone screen.
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    @Test
    fun addTradeIsVisibleWithoutScrollingWithManyTrades() {
        val repo = (composeRule.activity.application as AccountingApp).repository
        // The database is shared by all tests in this JVM: the trades are deleted again at the end.
        val ids = mutableListOf<Long>()
        // Synthetic tickers SYN00..SYN39, one share each: 40 holdings and 40 trade rows.
        runBlocking {
            repeat(40) { i ->
                ids += repo.addTrade(
                    date = LocalDate.of(2026, 1, 1).plusDays(i.toLong()),
                    ticker = "SYN%02d".format(i),
                    side = TradeSide.BUY,
                    quantity = 1.0,
                    amountCents = 1_000L + i,
                    note = "",
                    store = Store.BANK,
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.inv_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        try {
            composeRule.waitUntilAtLeastOneExists(hasText("SYN00"), timeoutMillis = 10_000)
            composeRule.onNodeWithText(str(R.string.inv_add_trade)).assertIsDisplayed()
        } finally {
            runBlocking { ids.forEach { repo.deleteTrade(it) } }
        }
    }

    /** Other investments: the transfer rows with investment words, a PAC trade (not listed), then the tab and a list. */
    @Test
    fun otherInvestmentsSectionListsItsRowsAndExcludesTradeMovements() {
        val repo = (composeRule.activity.application as AccountingApp).repository
        val rowIds = mutableListOf<Long>()
        var tradeId = 0L
        fun transfer(day: Int, description: String, cents: Long) = ExpenseEntity(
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
        // Synthetic rows; the trade's ticker PAC makes its movement "PAC ×1", a transfer row with an investment word.
        runBlocking {
            rowIds += repo.addExpense(transfer(10, "versamento fondo pensione", -10_000L))
            rowIds += repo.addExpense(transfer(20, "versamento fondo pensione", -10_000L))
            rowIds += repo.addExpense(transfer(12, "acquisto kraken", -5_000L))
            rowIds += repo.addExpense(transfer(14, "vendita azioni", 30_000L))
            tradeId = repo.addTrade(
                date = LocalDate.of(2026, 3, 1),
                ticker = "PAC",
                side = TradeSide.BUY,
                quantity = 1.0,
                amountCents = 1_000L,
                note = "",
                store = Store.BANK,
            )
        }
        fun detail(paid: Long, out: Long) = str(R.string.inv_other_detail, formatCents(paid), formatCents(out))
        try {
            composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
            composeRule.onNode(hasText(str(R.string.inv_title)) and isSelectable()).performClick()
            composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_other_title)), timeoutMillis = 10_000)
            composeRule.onNodeWithText(str(R.string.inv_other_title)).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(detail(20_000L, 0L)).performScrollTo().assertIsDisplayed()
            // The Crypto sub-tab has the same text: pick the clickable Other investments row.
            composeRule.onNode(hasText(str(R.string.inv_other_crypto)) and hasClickAction() and !isTabRole).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(detail(5_000L, 0L)).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(str(R.string.inv_other_securities)).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(detail(0L, 30_000L)).performScrollTo().assertIsDisplayed()

            composeRule.onNodeWithText(str(R.string.inv_other_pension)).performScrollTo().performClick()
            composeRule.waitUntilAtLeastOneExists(hasText("versamento fondo pensione"), timeoutMillis = 10_000)
            composeRule.onAllNodesWithText("versamento fondo pensione").assertCountEquals(2)
            composeRule.onNodeWithText(str(R.string.inv_other_pension)).assertIsDisplayed()
        } finally {
            runBlocking {
                rowIds.forEach { repo.deleteExpense(repo.getExpense(it)!!) }
                repo.deleteTrade(tradeId)
            }
        }
    }

    @Test
    fun investmentsTabShowsHoldingsAndAddTrade() {
        val repo = (composeRule.activity.application as AccountingApp).repository
        var id = 0L
        runBlocking {
            id = repo.addTrade(
                date = LocalDate.of(2026, 1, 1),
                ticker = "SYN",
                side = TradeSide.BUY,
                quantity = 2.0,
                amountCents = 2_000L,
                note = "",
                store = Store.BANK,
            )
        }
        try {
            composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
            composeRule.onNode(hasText(str(R.string.inv_title)) and isSelectable()).performClick()
            composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_holdings)), timeoutMillis = 10_000)
            composeRule.onNodeWithText(str(R.string.inv_holdings)).assertIsDisplayed()
            // The Stocks | Crypto switch sits above the holdings: the row may need a scroll.
            composeRule.onNodeWithText("SYN").performScrollTo().assertIsDisplayed()
            // On a short screen (under 480 dp high) the button is at the end of the list: scroll to it.
            composeRule.onNodeWithText(str(R.string.inv_add_trade)).performScrollTo().assertIsDisplayed()
        } finally {
            runBlocking { repo.deleteTrade(id) }
        }
    }
}
