package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountTransfer
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.model.Store
import app.accounting.model.TxKind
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

/** The transfer form between two accounts, on Robolectric. Synthetic data only: names "Synthetic savings" and "Synthetic card". */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class TransferEditScreenTest {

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

    @After
    fun tearDown() {
        // The screen leaves composition before the database closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private val bank get() = str(R.string.edit_seg_bank)
    private val cash get() = str(R.string.edit_seg_cash)
    private val save get() = str(R.string.edit_save)
    private val delete get() = str(R.string.edit_delete)

    /** Shows the form for [id] (null: a new transfer); returns whether onDone was called. */
    private fun showEdit(id: Long?): () -> Boolean {
        var done = false
        // activity.setContent, not the rule: a test may show several forms in turn.
        composeRule.activity.setContent { AppTheme { AccountTransferEditScreen(repo, id, onDone = { done = true }) } }
        composeRule.waitForIdle()
        return { done }
    }

    /** Typed text of the Nth text field: amount, then description. */
    private fun fieldText(index: Int): String? =
        composeRule.onAllNodes(hasSetTextAction())[index].fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun chips(text: String) = composeRule.onAllNodes(hasText(text) and isSelectable())

    private fun transferRows() = runBlocking { repo.observeMonthRows(day.year, day.monthValue).first() }

    private fun balance(store: Store) = runBlocking { repo.observeBalances().first()[store] }

    private fun transfer(amount: Long = 4_000, from: Store = Store.BANK, to: Store = Store.CASH) =
        AccountTransfer(day, amount, "Synthetic move", from, to)

    private fun typeAmount(text: String) {
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput(text)
        composeRule.waitForIdle()
    }

    @Test
    fun newTransferStartsFromBankToCash() {
        showEdit(null)
        composeRule.onNodeWithText(str(R.string.transfer_title_add)).assertIsDisplayed()
        // Chips: From (bank, cash), then To (bank, cash).
        chips(bank)[0].assertIsSelected()
        chips(cash)[0].assertIsNotSelected()
        chips(bank)[1].assertIsNotSelected()
        chips(cash)[1].assertIsSelected()
        composeRule.onNodeWithText(save).assertIsNotEnabled()
    }

    @Test
    fun saveWritesBothRowsAndBothBalances() {
        runBlocking { repo.setOpeningBalance(Store.BANK, 100_000, day) }
        val done = showEdit(null)
        typeAmount("25,00")
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput("Synthetic move")
        composeRule.waitUntilAtLeastOneExists(hasText(save) and isEnabled(), timeoutMillis = 10_000)
        composeRule.onNodeWithText(save).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val rows = transferRows().filter { it.kind == TxKind.TRANSFER }
        assertEquals(2, rows.size)
        assertEquals(setOf(-2_500L, 2_500L), rows.map { it.amountCents }.toSet())
        assertEquals(rows.map { it.store }.toSet(), setOf(Store.BANK, Store.CASH))
        assertEquals(97_500L, balance(Store.BANK))
        assertEquals(2_500L, balance(Store.CASH))
    }

    @Test
    fun choosingTheOtherSectionsAccountSwapsTheTwo() {
        showEdit(null)
        // From = cash: To moves to bank, so the two are never equal.
        chips(cash)[0].performClick()
        composeRule.waitForIdle()
        chips(cash)[0].assertIsSelected()
        chips(bank)[1].assertIsSelected()
        chips(bank)[0].assertIsNotSelected()
        chips(cash)[1].assertIsNotSelected()
    }

    @Test
    fun invalidAmountKeepsSaveOff() {
        showEdit(null)
        typeAmount("12,5x")
        composeRule.onNodeWithText(str(R.string.edit_amount_invalid)).assertIsDisplayed()
        composeRule.onNodeWithText(save).assertIsNotEnabled()
        // A fresh form for zero: the amount field cannot be cleared here.
        showEdit(null)
        typeAmount("0")
        composeRule.onNodeWithText(str(R.string.edit_amount_invalid)).assertIsDisplayed()
        composeRule.onNodeWithText(save).assertIsNotEnabled()
    }

    @Test
    fun editingFromEitherRowShowsTheSameTransfer() {
        runBlocking { repo.addAccountTransfer(transfer()) }
        val rows = transferRows()
        assertEquals(2, rows.size)
        for (row in rows) {
            showEdit(row.id)
            composeRule.waitUntilAtLeastOneExists(hasText(delete), timeoutMillis = 10_000)
            assertEquals("40.00", fieldText(0))
            chips(bank)[0].assertIsSelected()
            chips(cash)[1].assertIsSelected()
        }
    }

    @Test
    fun deleteRemovesBothRows() {
        runBlocking { repo.addAccountTransfer(transfer()) }
        val done = showEdit(transferRows().first().id)
        composeRule.waitUntilAtLeastOneExists(hasText(delete), timeoutMillis = 10_000)
        composeRule.onNodeWithText(delete).performScrollTo().performClick()
        composeRule.onNodeWithText(str(R.string.transfer_delete_message)).assertIsDisplayed()
        // The dialog's own Delete button is the last one in the tree.
        composeRule.onAllNodes(hasText(delete) and hasClickAction() and hasAnyAncestor(isDialog()))[0].performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }
        assertTrue(transferRows().isEmpty())
    }

    @Test
    fun closedAccountsAreOfferedOnlyWhenTheyBelongToTheTransfer() {
        val savings = runBlocking { repo.addAccount("Synthetic savings").also { repo.closeAccount(it) } }
        runBlocking { repo.addAccount("Synthetic old").also { repo.closeAccount(it) } }
        runBlocking { repo.addAccountTransfer(transfer(from = Store.BANK, to = savings)) }
        val row = transferRows().first { it.store == savings }

        showEdit(row.id)
        composeRule.waitUntilAtLeastOneExists(hasText("Synthetic savings"), timeoutMillis = 10_000)
        composeRule.onAllNodesWithText("Synthetic old").assertCountEquals(0)
        // Offered in both sections (two chips); still so after the user taps another chip.
        composeRule.onAllNodesWithText("Synthetic savings").assertCountEquals(2)
        chips(cash)[0].performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Synthetic savings").assertCountEquals(2)
        composeRule.onAllNodesWithText("Synthetic old").assertCountEquals(0)
    }

    @Test
    fun enteredValuesSurviveRecreation() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent { AppTheme { AccountTransferEditScreen(repo, null, onDone = {}) } }
        composeRule.waitForIdle()
        typeAmount("7,50")
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput("Synthetic move")
        composeRule.waitForIdle()
        chips(cash)[0].performClick()
        composeRule.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        assertEquals("7,50", fieldText(0))
        assertEquals("Synthetic move", fieldText(1))
        chips(cash)[0].assertIsSelected()
        chips(bank)[1].assertIsSelected()
    }
}
