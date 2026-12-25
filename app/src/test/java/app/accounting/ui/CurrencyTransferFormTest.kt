package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.CurrencyEntity
import app.accounting.data.ExpenseEntity
import app.accounting.data.RateEntity
import app.accounting.model.RateState
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import app.accounting.data.AccountTransfer
import app.accounting.data.ForeignAmount
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasAnyAncestor
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.assertIsNotEnabled

/**
 * The transfer form in several currencies, on Robolectric. Synthetic data only: accounts "Synthetic dollars", "Synthetic
 * pounds", "Synthetic both" and "Synthetic dollars two"; the rates are invented and stored as units per USD. Rates are
 * the closes of yesterday, so a transfer dated today uses them.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CurrencyTransferFormTest {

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
    private val day = LocalDate.now()
    private val yesterday = day.minusDays(1)

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private val save get() = str(R.string.edit_save)
    private val delete get() = str(R.string.edit_delete)
    private val bank get() = str(R.string.edit_seg_bank)

    /** Stores the close of [currency] yesterday (units per USD) and marks the rates final to the end of 2031. EUR is the main currency. */
    private fun seedRate(currency: String, perUsd: Double) = runBlocking {
        db.rateDao().upsertAll(listOf(RateEntity(currency, yesterday, perUsd)))
        db.currencyDao().upsertAll(listOf(CurrencyEntity(currency, main = currency == "EUR", ratesThrough = LocalDate.of(2031, 12, 31))))
    }

    private fun account(name: String, vararg codes: String): Store = runBlocking {
        repo.addAccount(name).also { if (codes.isNotEmpty()) repo.setAccountCurrencies(it, codes.toList()) }
    }

    private var pages = 0

    /** Shows the transfer form for [rowId] (null: a new transfer). */
    private fun showEdit(rowId: Long?, ensure: suspend (String, LocalDate) -> Boolean = { _, _ -> true }): () -> Boolean {
        var done = false
        // A new page each time, as in AppShell: a form does not write again after its onDone.
        val page = ++pages
        composeRule.activity.setContent {
            AppTheme { key(page) { AccountTransferEditScreen(repo, rowId, onDone = { done = true }, ensureRates = ensure) } }
        }
        composeRule.waitForIdle()
        return { done }
    }

    private fun chips(text: String) = composeRule.onAllNodes(hasText(text) and isSelectable())

    /** Typed text of the Nth text field: sent amount, then received amount when the currencies differ, then description. */
    private fun fieldText(index: Int): String? =
        composeRule.onAllNodes(hasSetTextAction())[index].fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    /** Waits until the Nth text field shows [text]: the rates load in the background, so a value follows them. */
    private fun awaitFieldText(index: Int, text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) { runCatching { fieldText(index) == text }.getOrDefault(false) }
    }

    private fun typeInto(index: Int, text: String) {
        composeRule.onAllNodes(hasSetTextAction())[index].performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun tapSave() {
        composeRule.onNodeWithText(save).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    /** Picks the account in the From (or To) section: the chips of the account are in both sections, in this order. */
    private fun pickFrom(name: String) {
        chips(name)[0].performClick()
        composeRule.waitForIdle()
    }

    private fun pickTo(name: String) {
        chips(name)[1].performClick()
        composeRule.waitForIdle()
    }

    private fun allRows(): List<ExpenseEntity> = runBlocking { db.expenseDao().getAll() }

    private fun transferRows(): List<ExpenseEntity> = allRows().filter { it.kind == TxKind.TRANSFER }

    /** The two rows of a transfer: the one out (negative) and the one in. Both are linked to each other. */
    private fun pairOf(): Pair<ExpenseEntity, ExpenseEntity> {
        val rows = transferRows()
        assertEquals(2, rows.size)
        assertEquals(rows.map { it.id }.toSet(), rows.map { it.peerId }.toSet())
        return rows.single { it.amountCents < 0 } to rows.single { it.amountCents > 0 }
    }

    @Test
    fun usdToEurBooksEqualAndOppositeMainValues() {
        seedRate("EUR", 0.9371)
        val dollars = account("Synthetic dollars", "USD")
        val done = showEdit(null)
        pickFrom("Synthetic dollars")
        pickTo(bank)
        typeInto(0, "50")
        // Received: the converted value until typed.
        awaitFieldText(1, "46.86")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val (out, into) = pairOf()
        assertEquals(dollars, out.store)
        assertEquals("USD", out.currency)
        assertEquals(-5_000L, out.nativeCents)
        assertEquals(RateState.MANUAL, out.rateState)
        assertEquals(-4_686L, out.amountCents)
        assertEquals(Store.BANK, into.store)
        assertEquals(null, into.currency)
        assertEquals(4_686L, into.amountCents)
    }

    @Test
    fun insideOneAccountTwoCurrenciesKeepSeparateValues() {
        seedRate("EUR", 0.9371)
        val both = account("Synthetic both", "EUR", "USD")
        showEdit(null)
        pickTo("Synthetic both")
        pickFrom("Synthetic both")
        // The same account on both sides: the other side took the other currency, so both sides show USD and EUR.
        composeRule.onAllNodes(hasText("USD") and isSelectable()).assertCountEquals(2)
        typeInto(0, "100")
        awaitFieldText(1, "106.71")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { !transferRows().isEmpty() }

        val (out, into) = pairOf()
        assertEquals(both, out.store)
        assertEquals(both, into.store)
        assertEquals(null, out.currency)
        assertEquals(-10_000L, out.amountCents)
        assertEquals("USD", into.currency)
        assertEquals(10_671L, into.nativeCents)
        assertEquals(10_000L, into.amountCents)
        assertEquals(RateState.MANUAL, into.rateState)
    }

    @Test
    fun usdToGbpBooksOneMainValueOnBothRows() {
        seedRate("EUR", 0.9371)
        seedRate("GBP", 0.79)
        account("Synthetic dollars", "USD")
        account("Synthetic pounds", "GBP")
        val done = showEdit(null)
        pickFrom("Synthetic dollars")
        pickTo("Synthetic pounds")
        typeInto(0, "50")
        // Both foreign: the main value of the sent side is shown under the received amount.
        composeRule.waitUntilAtLeastOneExists(hasText("€46.86") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.edit_in_main, "EUR")).assertIsDisplayed()
        val received = fieldText(1)
        assertNotNull(received)
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val (out, into) = pairOf()
        assertEquals("USD", out.currency)
        assertEquals("GBP", into.currency)
        assertEquals(-4_686L, out.amountCents)
        assertEquals(4_686L, into.amountCents)
        assertEquals(RateState.FINAL, out.rateState)
        assertEquals(RateState.MANUAL, into.rateState)
        assertEquals(received, centsToInputText(into.nativeCents!!))
    }

    @Test
    fun sameForeignCurrencyOnBothSidesUsesOneAmountAndTheSameRate() {
        seedRate("EUR", 0.9371)
        account("Synthetic dollars", "USD")
        account("Synthetic dollars two", "USD")
        val done = showEdit(null)
        pickFrom("Synthetic dollars")
        pickTo("Synthetic dollars two")
        // One amount: no received field.
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
        typeInto(0, "50")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val (out, into) = pairOf()
        assertEquals("USD", out.currency)
        assertEquals("USD", into.currency)
        assertEquals(-5_000L, out.nativeCents)
        assertEquals(5_000L, into.nativeCents)
        assertEquals(-4_686L, out.amountCents)
        assertEquals(4_686L, into.amountCents)
        assertEquals(RateState.FINAL, into.rateState)
    }

    @Test
    fun editingFillsTheFormBackFromEitherRow() {
        seedRate("EUR", 0.9371)
        account("Synthetic dollars", "USD")
        val done0 = showEdit(null)
        pickFrom("Synthetic dollars")
        pickTo(bank)
        typeInto(0, "50")
        awaitFieldText(1, "46.86")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done0() }

        val rows = transferRows()
        for (row in rows) {
            showEdit(row.id)
            composeRule.waitUntilAtLeastOneExists(hasText(delete), timeoutMillis = 10_000)
            assertEquals("50.00", fieldText(0))
            assertEquals("46.86", fieldText(1))
            chips("Synthetic dollars")[0].assertIsSelected()
            chips(bank)[1].assertIsSelected()
            chips(bank)[0].assertIsNotSelected()
        }
    }

    @Test
    fun editingAStoredUsdToEurTransferChangesBothRows() {
        seedRate("EUR", 0.9371)
        val dollars = account("Synthetic dollars", "USD")
        val done0 = showEdit(null)
        pickFrom("Synthetic dollars")
        pickTo(bank)
        typeInto(0, "50")
        awaitFieldText(1, "46.86")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done0() }

        val into = transferRows().single { it.amountCents > 0 }
        val done = showEdit(into.id)
        composeRule.waitUntilAtLeastOneExists(hasText(delete), timeoutMillis = 10_000)
        // Editing keeps the received amount as stored; both are changed here.
        typeInto(0, "60")
        typeInto(1, "56.17")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val (out, inRow) = pairOf()
        assertEquals(dollars, out.store)
        assertEquals(-6_000L, out.nativeCents)
        assertEquals(-5_617L, out.amountCents)
        assertEquals(5_617L, inRow.amountCents)
        assertEquals(RateState.MANUAL, out.rateState)
    }

    @Test
    fun aTransferBetweenTheMainCurrencyAccountsShowsNoNewElement() {
        showEdit(null)
        composeRule.onAllNodes(hasText(str(R.string.edit_currency))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(str(R.string.transfer_amount_received, "€"))).assertCountEquals(0)
        composeRule.onNodeWithText(str(R.string.edit_amount_label, "€")).assertIsDisplayed()
        chips(bank)[0].assertIsSelected()
        composeRule.onAllNodes(hasText(str(R.string.edit_in_main, "EUR"))).assertCountEquals(0)
    }

    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    @Test
    fun sameForeignCurrencyWithoutARateTakesATypedMainValueOnBothLegs() {
        // Offline: no rate for USD. Both accounts hold only USD, so the transfer is USD to USD.
        runBlocking {
            repo.setAccountCurrencies(Store.BANK, listOf("USD"))
            repo.setAccountCurrencies(Store.CASH, listOf("USD"))
        }
        val done = showEdit(null, ensure = { _, _ -> false })
        typeInto(0, "50")
        composeRule.onNode(hasText(str(R.string.edit_in_main, "EUR")) and hasClickAction()).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("40")
        composeRule.onNode(hasText(str(R.string.edit_save)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val (out, into) = pairOf()
        assertEquals("USD", out.currency)
        assertEquals("USD", into.currency)
        assertEquals(RateState.MANUAL, out.rateState)
        assertEquals(RateState.MANUAL, into.rateState)
        assertEquals(-4_000L, out.amountCents)
        assertEquals(4_000L, into.amountCents)
        assertEquals(-5_000L, out.nativeCents)
        assertEquals(5_000L, into.nativeCents)
    }

    @Test
    fun aYenTransferIsWholeAndRefusesDecimals() {
        seedRate("EUR", 0.9371)
        seedRate("JPY", 150.0)
        runBlocking { repo.setAccountCurrencies(Store.CASH, listOf("JPY")) }
        val done = showEdit(null)
        typeInto(0, "100")
        composeRule.waitUntil(timeoutMillis = 10_000) { runCatching { fieldText(1)?.isNotEmpty() == true }.getOrDefault(false) }
        // The received yen amount is a whole number of units.
        assertTrue(fieldText(1)!!.matches(Regex("\\d+")))
        typeInto(1, "10.5")
        composeRule.onNodeWithText(str(R.string.edit_amount_no_decimals)).assertIsDisplayed()
        composeRule.onNodeWithText(save).assertIsNotEnabled()
        typeInto(1, "16000")
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        val (out, into) = pairOf()
        assertEquals(1_600_000L, into.nativeCents)
        assertEquals(0L, into.nativeCents!! % 100)
    }

    @Test
    fun changingTheCurrencyMakesTheReceivedAmountFollowTheRateAgain() {
        seedRate("EUR", 0.9371)
        runBlocking {
            repo.setAccountCurrencies(Store.BANK, listOf("EUR", "USD"))
            repo.setAccountCurrencies(Store.CASH, listOf("EUR", "USD"))
        }
        showEdit(null)
        typeInto(0, "100")
        // To side: the second USD chip (the From side shows the first).
        chips("USD")[1].performClick()
        composeRule.waitForIdle()
        awaitFieldText(1, "106.71")
        typeInto(1, "7")
        assertEquals("7", fieldText(1))
        // Euro on the To side, then dollars again: the received amount is the rate's value, not the typed 7.
        chips("EUR")[1].performClick()
        composeRule.waitForIdle()
        chips("USD")[1].performClick()
        composeRule.waitForIdle()
        awaitFieldText(1, "106.71")
    }

    @Test
    fun aStoredCurrencyRemovedFromTheAccountDoesNotCrashWhenTheSidesMeet() {
        seedRate("EUR", 0.9371)
        val card = account("Synthetic card", "EUR")
        // The card lists only euro, but the stored received leg is dollars.
        runBlocking {
            repo.addAccountTransfer(
                AccountTransfer(
                    date = LocalDate.now().minusDays(1),
                    amountCents = 4_686L,
                    description = "Synthetic move",
                    from = card,
                    to = card,
                    received = ForeignAmount("USD", 5_000L, mainCents = 4_686L),
                ),
            )
        }
        val row = transferRows().first { it.amountCents > 0 }
        showEdit(row.id)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)
        // Tapping the euro chip of the receiving side makes both sides the same euro account: no other currency to offer.
        chips("EUR")[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(save).assertIsNotEnabled()
    }
}
