package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.isSelectable
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.model.TradeSide
import app.accounting.model.Store
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** A sub-tab of the Investments tab (the Segmented switch): a tab role with this label. */
internal val isTabRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
internal fun sectionTab(label: String) = hasText(label) and isTabRole

/**
 * The Stocks | Crypto sub-tabs of the Investments tab, on Robolectric. Synthetic data only:
 * the coin "Alphacoin", the stock "AAA", the bank row "Bonifico Kraken".
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class InvestmentsSectionTest {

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

    private fun selectSection(label: String) {
        composeRule.onNode(sectionTab(label)).performClick()
        composeRule.waitForIdle()
    }

    private fun seedStockAndCrypto() = runBlocking {
        repo.addCryptoTransfer(LocalDate.of(2026, 1, 5), 100_000, "", Store.BANK)
        repo.addCryptoTrade(LocalDate.of(2026, 1, 10), "Alphacoin", TradeSide.BUY, 0.5, 40_000, "")
        repo.addTrade(LocalDate.of(2026, 1, 12), "AAA", TradeSide.BUY, 10.0, 50_000, "", Store.BANK)
    }

    @Test
    fun stocksShowsStockRowsAndCryptoShowsOnlyCrypto() {
        seedStockAndCrypto()
        show()
        openInvestments()
        composeRule.waitUntilAtLeastOneExists(hasText("AAA") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText(str(R.string.inv_crypto_cash))).assertCountEquals(0)
        composeRule.onAllNodes(hasText("Alphacoin")).assertCountEquals(0)

        selectSection(str(R.string.inv_section_crypto))
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_cash)), timeoutMillis = 10_000)
        composeRule.onNodeWithText("Alphacoin").assertIsDisplayed()
        composeRule.onAllNodes(hasText("AAA") and hasClickAction()).assertCountEquals(0)
        // The crypto section has its own Holdings (the coin row and the cash row), and no stock rows.
        composeRule.onAllNodes(hasText(str(R.string.inv_holdings))).assertCountEquals(1)
        composeRule.onAllNodes(hasText(str(R.string.inv_other_title))).assertCountEquals(0)
    }

    @Test
    fun cryptoSubTabStaysSelectedAfterCoinPageBack() {
        seedStockAndCrypto()
        show()
        openInvestments()
        selectSection(str(R.string.inv_section_crypto))
        composeRule.waitUntilAtLeastOneExists(hasText("Alphacoin") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText("Alphacoin") and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_add_trade)), timeoutMillis = 10_000)

        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_cash)), timeoutMillis = 10_000)
        composeRule.onNode(sectionTab(str(R.string.inv_section_crypto))).assertIsSelected()
    }

    @Test
    fun addTradeOnCryptoOpensFormWithCryptoSelected() {
        seedStockAndCrypto()
        show()
        openInvestments()
        selectSection(str(R.string.inv_section_crypto))
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_add_trade)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).performClick()

        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_coin)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_coin)).assertIsDisplayed()
        composeRule.onNode(sectionTab(str(R.string.inv_asset_crypto))).assertIsSelected()
    }
}
