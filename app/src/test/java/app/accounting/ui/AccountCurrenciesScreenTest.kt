package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.util.Locale

/**
 * The currencies of an account in its dialog: the picker, the list line, a currency with entries, and a close with a
 * balance in a foreign currency. Synthetic data only: account "Savings", amounts in round units. The rates refresh is
 * a counter, so no test reaches the network. Dialogs with a text field are at 320 dp (see [SymbolSearchDialogTest]).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class AccountCurrenciesScreenTest {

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
    private val day = LocalDate.of(2026, 3, 1)
    private var refreshes = 0

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun strf(id: Int, arg: String): String = composeRule.activity.getString(id, arg)

    private fun currenciesOf(store: Store): List<String>? = runBlocking { repo.observeAccountCurrencies().first()[store] }

    private fun dialogButton(text: String) = composeRule.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog()))

    /** The last Save on screen: the picker's when it is open over the account dialog, else the account's. */
    private fun topSave(): SemanticsNodeInteraction {
        val saves = composeRule.onAllNodes(hasText(str(R.string.edit_save)) and hasClickAction() and hasAnyAncestor(isDialog()))
        return saves[saves.fetchSemanticsNodes().size - 1]
    }

    private fun showPage() {
        composeRule.setContent {
            AppTheme { AccountsScreen(repo, onBack = {}, onCurrencyAdded = { refreshes++ }) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.acc_help)), timeoutMillis = 10_000)
    }

    private fun name(code: String): String = currencyName(code, Locale.getDefault())

    /** Adds one foreign row (an opening balance in [code], [native] units) to [store], as a saved row would be. */
    private fun foreignOpening(store: Store, code: String, native: Long) = runBlocking {
        db.expenseDao().insert(
            ExpenseEntity(
                date = day, amountCents = native, description = "", categoryId = null, store = store,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.OPENING,
                currency = code, nativeCents = native, rateState = RateState.MANUAL,
            ),
        )
    }

    @Test
    fun addingUsdToTheBankStoresBothCurrenciesAndStartsARatesRefresh() {
        showPage()
        composeRule.onNode(hasText(str(R.string.store_bank)) and hasClickAction()).performClick()
        composeRule.onNode(hasText(str(R.string.cur_currencies)) and hasClickAction()).performClick()
        composeRule.onNode(hasScrollAction() and hasAnyAncestor(isDialog())).performScrollToNode(hasText(name("USD")) and isSelectable())
        composeRule.onNode(hasText(name("USD")) and isSelectable()).performClick()
        topSave().performClick() // the picker
        topSave().performClick() // the account dialog, now on top
        composeRule.waitUntil(timeoutMillis = 10_000) { currenciesOf(Store.BANK) == listOf("EUR", "USD") }
        composeRule.waitUntil(timeoutMillis = 10_000) { refreshes == 1 }
        composeRule.onNodeWithText("EUR, USD").assertIsDisplayed()
    }

    @Test
    fun aNewAccountInUsdIsSavedWithItsCurrency() {
        showPage()
        composeRule.onNodeWithText(str(R.string.acc_add)).performClick()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Travel")
        composeRule.onNode(hasText(str(R.string.cur_currencies)) and hasClickAction()).performClick()
        composeRule.onNode(hasText(name("EUR")) and isSelectable()).performClick()
        composeRule.onNode(hasScrollAction() and hasAnyAncestor(isDialog())).performScrollToNode(hasText(name("USD")) and isSelectable())
        composeRule.onNode(hasText(name("USD")) and isSelectable()).performClick()
        topSave().performClick() // the picker
        topSave().performClick() // the account dialog, now on top
        composeRule.waitUntil(timeoutMillis = 10_000) { runBlocking { repo.observeAccounts().first() }.any { it.name == "Travel" } }
        val store = runBlocking { repo.observeAccounts().first() }.first { it.name == "Travel" }.store
        composeRule.waitUntil(timeoutMillis = 10_000) { currenciesOf(store) == listOf("USD") }
        composeRule.waitUntil(timeoutMillis = 10_000) { refreshes == 1 }
        composeRule.onNodeWithText("USD").assertIsDisplayed()
    }

    @Test
    fun aCurrencyWithEntriesCannotBeRemoved() {
        val store = runBlocking { repo.addAccount("Savings") }
        runBlocking { repo.setAccountCurrencies(store, listOf("EUR", "USD")) }
        foreignOpening(store, "USD", 5000)
        showPage()
        composeRule.onNode(hasText("Savings") and hasClickAction()).performClick()
        composeRule.onNode(hasText(str(R.string.cur_currencies)) and hasClickAction()).performClick()
        composeRule.onNodeWithText(str(R.string.cur_has_entries), substring = true).assertIsDisplayed()
        composeRule.onNode(hasText(name("USD")) and isSelectable()).assertIsNotEnabled()
        composeRule.onNode(hasText(name("USD")) and isSelectable()).performClick()
        topSave().performClick()
        dialogButton(str(R.string.edit_save)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        assertEquals(listOf("EUR", "USD"), currenciesOf(store))
    }

    @Test
    fun theListShowsTheCodesOfAnAccountThatIsNotOnlyTheMainCurrency() {
        val store = runBlocking { repo.addAccount("Savings") }
        runBlocking { repo.setAccountCurrencies(store, listOf("USD", "EUR")) }
        showPage()
        composeRule.onNodeWithText("USD, EUR").assertIsDisplayed()
    }

    @Test
    fun closingWithAForeignBalanceExplainsTheBalanceInItsCurrency() {
        val store = runBlocking { repo.addAccount("Savings") }
        foreignOpening(store, "USD", 5000)
        showPage()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(strf(R.string.acc_close_named, "Savings")), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(strf(R.string.acc_close_named, "Savings")).performClick()
        composeRule.onNodeWithText(strf(R.string.acc_not_empty_title, "Savings")).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.acc_not_empty_message, formatCents(5000L, currency = "USD"))).assertIsDisplayed()
        dialogButton(str(R.string.inv_ok)).performClick()
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
    }
}
