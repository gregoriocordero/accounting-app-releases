package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.TradeEntity
import app.accounting.model.AssetClass
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * The trade form in crypto mode and for imported or stock trades, on Robolectric. Synthetic data only:
 * coin "Coinone", stock "AAA".
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CryptoTradeFormTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    @After
    fun tearDown() {
        // The screen leaves composition before the database closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    /** Shows the trade form for [id] (null: a new trade) and returns whether onDone was called. */
    private fun show(id: Long?): () -> Boolean {
        var done = false
        composeRule.setContent { AppTheme { TradeEditScreen(repo, id, onDone = { done = true }) } }
        composeRule.waitForIdle()
        return { done }
    }

    /** Typed text of the Nth text field (coin or ticker, quantity, amount or price, note). */
    private fun fieldText(index: Int): String? =
        composeRule.onAllNodes(hasSetTextAction())[index].fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun save() {
        composeRule.onNodeWithText(str(R.string.inv_save)).performScrollTo().assertIsEnabled().performClick()
    }

    /** The top bar stays on screen while the form scrolls down to Save. */
    @Test
    fun titleAndBackStayVisibleAfterScrollingToSave() {
        show(null)
        composeRule.onNodeWithText(str(R.string.inv_save)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.inv_add_trade)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).assertIsDisplayed()
    }

    @Test
    fun newCryptoTradeIsSavedWithoutLedgerRow() {
        val done = show(null)
        composeRule.onNodeWithText(str(R.string.inv_asset_crypto)).performClick()
        composeRule.waitForIdle()
        // Text fields in order: coin, quantity, amount, note.
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("Coinone")
        fields[1].performTextInput("0.12345678")
        fields[2].performTextInput("250")
        composeRule.onNodeWithText(str(R.string.inv_crypto_price_label, "€")).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.inv_account))).assertCountEquals(0)
        save()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trades = runBlocking { db.tradeDao().observeAll().first() }
        assertEquals(1, trades.size)
        val trade = trades.single()
        assertEquals(AssetClass.CRYPTO, trade.asset)
        assertEquals(Source.MANUAL, trade.source)
        assertNull(trade.movementId)
        assertEquals(0.12345678, trade.quantity, 0.0)
        assertEquals(25_000L, trade.amountCents)
        assertEquals(0, runBlocking { db.expenseDao().observeAllRange(LocalDate.of(2000, 1, 1), LocalDate.of(2100, 1, 1)).first() }.size)
    }

    @Test
    fun coinBuyWithoutDepositShowsCashWarningAndStillSaves() {
        val done = show(null)
        composeRule.onNodeWithText(str(R.string.inv_asset_crypto)).performClick()
        composeRule.waitForIdle()
        // Text fields in order: coin, quantity, amount, note.
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("Coinone")
        fields[1].performTextInput("1")
        fields[2].performTextInput("100")
        val warning = str(R.string.inv_crypto_cash_warning, formatCents(-10_000))
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(warning)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(warning).assertIsDisplayed()
        save()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trades = runBlocking { db.tradeDao().observeAll().first() }
        assertEquals(1, trades.size)
        assertEquals(10_000L, trades.single().amountCents)
    }

    @Test
    fun coinBuyWithDepositShowsNoCashWarning() {
        runBlocking { repo.addCryptoTransfer(LocalDate.of(2026, 3, 1), 20_000L, "", Store.BANK) }
        show(null)
        composeRule.onNodeWithText(str(R.string.inv_asset_crypto)).performClick()
        composeRule.waitForIdle()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("Coinone")
        fields[1].performTextInput("1")
        fields[2].performTextInput("300")
        // Warning shows once the deposit has loaded: 300 - 200 = -100.
        val warning = str(R.string.inv_crypto_cash_warning, formatCents(-10_000))
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(warning)).fetchSemanticsNodes().isNotEmpty()
        }
        fields[2].performTextReplacement("100")
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText(warning)).assertCountEquals(0)
        composeRule.onAllNodes(hasText("Add a deposit first", substring = true)).assertCountEquals(0)
    }

    @Test
    fun editManualCryptoTradeKeepsQuantity() {
        val id = runBlocking { repo.addCryptoTrade(LocalDate.of(2026, 3, 1), "Coinone", TradeSide.BUY, 0.12345678, 25_000, "") }
        val done = show(id)
        // Prefilled once the trade has loaded.
        composeRule.waitUntil(timeoutMillis = 10_000) { fieldText(1) == "0.12345678" }
        assertEquals("250.00", fieldText(2))
        save()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = runBlocking { repo.getTrade(id) }!!
        assertEquals(0.12345678, trade.quantity, 0.0)
        assertEquals(25_000L, trade.amountCents)
        assertEquals(AssetClass.CRYPTO, trade.asset)
    }

    @Test
    fun importedCryptoTradeIsReadOnly() {
        val id = runBlocking {
            db.tradeDao().insert(
                TradeEntity(
                    date = LocalDate.of(2026, 4, 2),
                    ticker = "Coinone",
                    side = TradeSide.BUY,
                    quantity = 2.0,
                    amountCents = 10_000,
                    note = "",
                    source = Source.IMPORT,
                    movementId = null,
                    asset = AssetClass.CRYPTO,
                ),
            )
        }
        show(id)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(str(R.string.inv_imported_note))).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(str(R.string.inv_imported_note)).assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        composeRule.onAllNodes(hasText(str(R.string.inv_save))).assertCountEquals(0)
    }

    @Test
    fun manualStockTradeStaysEditableWithAccount() {
        val id = runBlocking { repo.addTrade(LocalDate.of(2026, 5, 3), "AAA", TradeSide.BUY, 3.0, 30_000, "", Store.BANK) }
        show(id)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(str(R.string.inv_account))).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(str(R.string.inv_account)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.inv_imported_note))).assertCountEquals(0)
        composeRule.onNodeWithText(str(R.string.inv_save)).performScrollTo().assertIsEnabled()
    }

    @Test
    fun newStockTradeReadsThreeDecimalPriceAsDecimals() {
        val done = show(null)
        // Stock is the default; text fields in order: ticker, quantity, price, note.
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("AAA")
        fields[1].performTextInput("2")
        fields[2].performTextInput("12.345")
        composeRule.onNodeWithText(formatCents(2_469)).performScrollTo().assertIsDisplayed()
        save()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = runBlocking { db.tradeDao().observeAll().first() }.single()
        assertEquals(2_469L, trade.amountCents)
        assertEquals(2.0, trade.quantity, 0.0)
    }

    @Test
    fun newCryptoTradeAcceptsEightDecimalQuantityAndCommaAmount() {
        val done = show(null)
        composeRule.onNodeWithText(str(R.string.inv_asset_crypto)).performClick()
        composeRule.waitForIdle()
        // Text fields in order: coin, quantity, amount, note.
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("Coinone")
        fields[1].performTextInput("0.00012345")
        fields[2].performTextInput("3,70")
        save()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = runBlocking { db.tradeDao().observeAll().first() }.single()
        assertEquals(370L, trade.amountCents)
        assertEquals(0.00012345, trade.quantity, 0.0)
    }
}
