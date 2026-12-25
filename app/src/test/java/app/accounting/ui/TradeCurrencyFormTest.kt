package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.CryptoTransferEntity
import app.accounting.data.CurrencyEntity
import app.accounting.data.ExpenseEntity
import app.accounting.data.ForeignAmount
import app.accounting.data.RateEntity
import app.accounting.data.TradeEntity
import app.accounting.model.AssetClass
import app.accounting.model.RateState
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Trades and deposits in several currencies: the trade form (stock and coin), the gift, and the deposit or withdrawal
 * form, on Robolectric. Synthetic data only: account "Travel card", stock "AAA", coin "Coinone".
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class TradeCurrencyFormTest {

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
    private val today = LocalDate.now()
    private val yesterday = today.minusDays(1)

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private val save get() = str(R.string.inv_save)

    /** Stores the close of [currency] yesterday (units per USD). EUR is the main currency, so its rate is the one that counts. */
    private fun seedRate(currency: String, perUsd: Double) = runBlocking {
        db.rateDao().upsertAll(listOf(RateEntity(currency, yesterday, perUsd)))
        db.currencyDao().upsertAll(listOf(CurrencyEntity(currency, main = currency == "EUR", ratesThrough = LocalDate.of(2031, 12, 31))))
    }

    private fun account(name: String, vararg codes: String): Store = runBlocking {
        repo.addAccount(name).also { if (codes.isNotEmpty()) repo.setAccountCurrencies(it, codes.toList()) }
    }

    private var pages = 0

    /** Shows the trade form for [id] (null: a new trade); returns whether onDone was called. */
    private fun showTrade(id: Long?): () -> Boolean {
        var done = false
        // A new page each time, as in AppShell: a form does not write again after its onDone.
        val page = ++pages
        composeRule.activity.setContent {
            AppTheme { key(page) { TradeEditScreen(repo, id, onDone = { done = true }) } }
        }
        composeRule.waitForIdle()
        return { done }
    }

    /** Shows the deposit or withdrawal form for [id] (null: a new one); returns whether onDone was called. */
    private fun showDeposit(id: Long?): () -> Boolean {
        var done = false
        // A new page each time, as in AppShell: a form does not write again after its onDone.
        val page = ++pages
        composeRule.activity.setContent {
            AppTheme { key(page) { CryptoTransferEditScreen(repo, id, onDone = { done = true }) } }
        }
        composeRule.waitForIdle()
        return { done }
    }

    /** Chips of one currency: the segmented options with that code. */
    private fun chips(text: String) = composeRule.onAllNodes(hasText(text) and isSelectable())

    /** Typed text of the Nth text field. */
    private fun fieldText(index: Int): String? =
        composeRule.onAllNodes(hasSetTextAction())[index].fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun typeInto(index: Int, text: String) {
        composeRule.onAllNodes(hasSetTextAction())[index].performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun tapSave() {
        composeRule.onNodeWithText(save).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun allTrades(): List<TradeEntity> = runBlocking { db.tradeDao().observeAll().first() }

    private fun allTransfers(): List<CryptoTransferEntity> = runBlocking { repo.observeCryptoTransfers().first() }

    private fun ledgerRows(): List<ExpenseEntity> = runBlocking {
        db.expenseDao().observeAllRange(LocalDate.of(2000, 1, 1), LocalDate.of(2100, 1, 1)).first()
    }

    @Test
    fun aUsdStockTradeFromAMultiCurrencyAccountBooksDollarsAndItsEuroValue() {
        seedRate("EUR", 0.9371)
        account("Travel card", "EUR", "USD")
        val done = showTrade(null)
        composeRule.onNodeWithText("Travel card").performClick()
        composeRule.waitForIdle()
        chips("USD").onFirst().performClick()
        composeRule.waitForIdle()
        typeInto(0, "AAA")
        typeInto(1, "10")
        typeInto(2, "25")
        composeRule.onNodeWithText(str(R.string.edit_in_main, "EUR")).performScrollTo().assertIsDisplayed()
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = allTrades().single()
        assertEquals("USD", trade.currency)
        assertEquals(25_000L, trade.nativeCents)
        // 250.00 USD at 0.9371 is 234.275 EUR, rounded half up to 234.28 EUR: the euro value in the holdings.
        assertEquals(23_428L, trade.amountCents)
        val movement = ledgerRows().single { it.id == trade.movementId }
        assertEquals("USD", movement.currency)
        assertEquals(-25_000L, movement.nativeCents)
        assertEquals(-23_428L, movement.amountCents)
    }

    @Test
    fun aGiftIsInMainCurrencyAndOffersNoCurrencyChips() {
        seedRate("EUR", 0.9371)
        account("Travel card", "EUR", "USD")
        val done = showTrade(null)
        composeRule.onNodeWithText(str(R.string.inv_gift_switch)).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText("USD") and isSelectable()).assertCountEquals(0)
        typeInto(0, "AAA")
        typeInto(1, "4")
        typeInto(2, "30")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = allTrades().single()
        assertNull(trade.movementId)
        assertNull(trade.currency)
        assertEquals(12_000L, trade.amountCents)
    }

    @Test
    fun aCoinTradeInUsdWarnsAgainstTheCashOfThatCurrencyOnly() {
        seedRate("EUR", 0.9371)
        // 100.00 EUR and 50.00 USD on the exchange: a 80 USD buy takes the dollars below zero, a 80 EUR buy does not.
        runBlocking {
            repo.addCryptoTransfer(yesterday, 10_000L, "", Store.BANK)
            repo.addCryptoTransfer(yesterday, 5_000L, "", Store.BANK, ForeignAmount("USD", 5_000L, 4_686L))
        }
        val done = showTrade(null)
        composeRule.onNodeWithText(str(R.string.inv_asset_crypto)).performClick()
        composeRule.waitForIdle()
        typeInto(0, "Coinone")
        typeInto(1, "1")
        typeInto(2, "80")
        chips("USD").onFirst().performClick()
        composeRule.waitForIdle()
        chips("USD").onFirst().assertIsSelected()
        // The cash loads in the background: wait for the warning, then count it (it may be below the visible part of the form).
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_crypto_cash_warning, formatCents(-3_000L, currency = "USD"))), timeoutMillis = 10_000)
        composeRule.onAllNodes(hasText(str(R.string.inv_crypto_cash_warning, formatCents(-3_000L, currency = "USD")))).assertCountEquals(1)

        chips("EUR").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText(str(R.string.inv_crypto_cash_warning, formatCents(-3_000L, currency = "USD")))).assertCountEquals(0)

        chips("USD").onFirst().performClick()
        composeRule.waitForIdle()
        // The dollar rate loads after the switch: Save is enabled once it has.
        composeRule.waitUntil(timeoutMillis = 10_000) { runCatching { composeRule.onNodeWithText(save).assertIsEnabled() }.isSuccess }
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        val trade = allTrades().single()
        assertEquals(AssetClass.CRYPTO, trade.asset)
        assertEquals("USD", trade.currency)
        assertEquals(8_000L, trade.nativeCents)
        assertEquals(7_497L, trade.amountCents)
    }

    @Test
    fun aUsdDepositAndAWithdrawalAreRecordedInDollars() {
        seedRate("EUR", 0.9371)
        account("Travel card", "EUR", "USD")
        val done = showDeposit(null)
        composeRule.onNodeWithText("Travel card").performClick()
        composeRule.waitForIdle()
        chips("USD").onFirst().performClick()
        composeRule.waitForIdle()
        typeInto(0, "50")
        // 50.00 USD at 0.9371 is 46.855 EUR, rounded half up to 46.86 EUR.
        composeRule.onNodeWithText(str(R.string.edit_in_main, "EUR")).performScrollTo().assertIsDisplayed()
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val deposit = allTransfers().single()
        assertEquals(5_000L, deposit.nativeCents)
        assertEquals(4_686L, deposit.amountCents)
        assertEquals("USD", deposit.currency)

        val done2 = showDeposit(null)
        composeRule.onNodeWithText("Travel card").performClick()
        composeRule.waitForIdle()
        chips("USD").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(str(R.string.inv_crypto_withdrawal)).performClick()
        composeRule.waitForIdle()
        typeInto(0, "20")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done2() }

        val withdrawal = allTransfers().first { it.id != deposit.id }
        assertEquals(-2_000L, withdrawal.nativeCents)
        // 20.00 USD at 0.9371 is 18.742 EUR, rounded to 18.74 EUR.
        assertEquals(-1_874L, withdrawal.amountCents)
        assertEquals("USD", withdrawal.currency)
    }

    @Test
    fun editingAManualTradeKeepsItsTypedValueWhenOnlyTheNoteChanges() {
        seedRate("EUR", 0.9371)
        val id = runBlocking {
            repo.addTrade(
                yesterday,
                "AAA",
                TradeSide.BUY,
                2.0,
                0L,
                "",
                Store.BANK,
                ForeignAmount("USD", 10_000L, 9_000L),
            )
        }
        val done = showTrade(id)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.inv_save)), timeoutMillis = 10_000)
        typeInto(3, "new note")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = allTrades().single()
        assertEquals("USD", trade.currency)
        assertEquals(10_000L, trade.nativeCents)
        assertEquals(9_000L, trade.amountCents)
        assertEquals(RateState.MANUAL, trade.rateState)
        assertEquals("new note", trade.note)
    }

    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    @Test
    fun withoutARateTheTradeTakesATypedMainValue() {
        account("Travel card", "EUR", "USD")
        val done = showTrade(null)
        composeRule.onNodeWithText("Travel card").performClick()
        composeRule.waitForIdle()
        chips("USD").onFirst().performClick()
        composeRule.waitForIdle()
        typeInto(0, "AAA")
        typeInto(1, "10")
        typeInto(2, "25")
        composeRule.onNodeWithText(str(R.string.edit_rate_none, "EUR")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(save).assertIsNotEnabled()

        composeRule.onNodeWithText(str(R.string.edit_in_main, "EUR")).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("240")
        composeRule.onNode(hasText(str(R.string.edit_save)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(save).assertIsEnabled()
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = allTrades().single()
        assertEquals("USD", trade.currency)
        assertEquals(25_000L, trade.nativeCents)
        assertEquals(24_000L, trade.amountCents)
        assertEquals(RateState.MANUAL, trade.rateState)
    }

    @Test
    fun changingTheAccountKeepsTheChosenMainCurrency() {
        seedRate("EUR", 0.9371)
        account("Travel card", "USD", "EUR")
        account("Card two", "USD", "EUR")
        val done = showTrade(null)
        composeRule.onNodeWithText("Travel card").performClick()
        composeRule.waitForIdle()
        chips("EUR").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Card two").performClick()
        composeRule.waitForIdle()
        typeInto(0, "AAA")
        typeInto(1, "10")
        typeInto(2, "25")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = allTrades().single()
        // Euro stays euro: the other account lists dollars first, but the form does not jump to them.
        assertNull(trade.currency)
        assertEquals(25_000L, trade.amountCents)
    }

    @Test
    fun aStoredEuroTradeOnAnAccountThatListsOnlyDollarsKeepsItsEuro() {
        val oldCard = account("Old card", "USD")
        val id = runBlocking { repo.addTrade(yesterday, "AAA", TradeSide.BUY, 2.0, 5_000L, "", oldCard, null) }
        val done = showTrade(id)
        composeRule.waitUntilAtLeastOneExists(hasText(save), timeoutMillis = 10_000)
        // Both codes are offered: the dollars of the account and the euro of the stored row.
        chips("EUR").assertCountEquals(1)
        chips("USD").assertCountEquals(1)
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = allTrades().single()
        assertNull(trade.currency)
        assertEquals(5_000L, trade.amountCents)
    }

    @Test
    fun switchingTheGiftOffTakesTheCurrencyOfTheAccountAndNotTheMainOne() {
        seedRate("EUR", 0.9371)
        // The bank account lists dollars only: a gift received in euro, once booked on the bank, is in dollars.
        runBlocking { repo.setAccountCurrencies(Store.BANK, listOf("USD")) }
        // Dated today: the rate of a day is the one before it, which is yesterday's.
        val id = runBlocking { repo.addTrade(today, "AAA", TradeSide.BUY, 2.0, 6_000L, "", null, null) }
        val done = showTrade(id)
        composeRule.waitUntilAtLeastOneExists(hasText(save), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.inv_gift_switch)).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.waitForIdle()
        // The dollar rate loads after the switch: Save is enabled once it has.
        composeRule.waitUntil(timeoutMillis = 10_000) { runCatching { composeRule.onNodeWithText(save).assertIsEnabled() }.isSuccess }
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = allTrades().single()
        assertEquals("USD", trade.currency)
        assertEquals(6_000L, trade.nativeCents)
        assertNotNull(trade.movementId)
    }

    @Test
    fun aNewCoinTradeStartsOnTheExchangeCurrencyWhenTheMainOneHoldsNoCash() {
        seedRate("EUR", 0.9371)
        runBlocking { repo.addCryptoTransfer(yesterday, 4_686L, "", Store.BANK, ForeignAmount("USD", 5_000L, 4_686L)) }
        val done = showTrade(null)
        composeRule.onNodeWithText(str(R.string.inv_asset_crypto)).performClick()
        composeRule.waitForIdle()
        composeRule.waitUntilAtLeastOneExists(hasText("USD") and isSelectable(), timeoutMillis = 10_000)
        typeInto(0, "Coinone")
        typeInto(1, "1")
        typeInto(2, "10")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val trade = allTrades().single()
        assertEquals("USD", trade.currency)
        assertEquals(1_000L, trade.nativeCents)
    }

    @Test
    fun aStoredYenDepositOpensWithWholeUnitsAndSaves() {
        val bank = Store.BANK
        val row = runBlocking {
            repo.addCryptoTransfer(yesterday, 3_000L, "", bank, ForeignAmount("JPY", 500_000L, 3_000L))
            repo.observeCryptoTransfers().first().single()
        }
        val done = showDeposit(row.id)
        composeRule.waitUntilAtLeastOneExists(hasText(save), timeoutMillis = 10_000)
        // Five thousand yen: whole units, no decimals.
        assertEquals("5000", fieldText(0))
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val saved = allTransfers().single()
        assertEquals("JPY", saved.currency)
        assertEquals(500_000L, saved.nativeCents)
    }
}
