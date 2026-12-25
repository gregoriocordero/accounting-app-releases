package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountTransfer
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotMoveEntity
import app.accounting.model.CategoryKind
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * The Accounts page, Settings' row to it, and the account chips of the forms and of Opening balances.
 * Robolectric. Synthetic data only: account names "Savings" and "Prepaid", amounts in round euros.
 *
 * The add and rename dialogs hold a text field. Their tests set a 320 dp wide screen with a method-level `@Config`:
 * an AlertDialog with a text field never goes idle in a wider window (see [SymbolSearchDialogTest]). Name rules are in
 * [AccountNameRulesTest].
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class AccountsScreenTest {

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
    private val day = LocalDate.of(2026, 3, 1)

    @After
    fun tearDown() {
        // The screen leaves composition before the database closes.
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun strf(id: Int, arg: String): String = composeRule.activity.getString(id, arg)

    private fun accounts() = runBlocking { repo.observeAccounts().first() }

    private fun addAccount(name: String): Store = runBlocking { repo.addAccount(name) }

    private fun dialogButton(text: String) = composeRule.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun fieldText(index: Int): String? =
        composeRule.onAllNodes(hasSetTextAction())[index].fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun showPage(): () -> Boolean {
        var back = false
        composeRule.setContent { AppTheme { AccountsScreen(repo, onBack = { back = true }) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.acc_help)), timeoutMillis = 10_000)
        return { back }
    }

    @Test
    fun deleteRemovesAnAccountWithoutEntries() {
        val store = addAccount("Savings")
        showPage()
        val deleteButton = composeRule.onNodeWithContentDescription(strf(R.string.cat_delete_named, "Savings"))
        deleteButton.assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText(strf(R.string.acc_delete_title, "Savings")).assertIsDisplayed()
        dialogButton(str(R.string.edit_delete)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { accounts().none { it.store == store } }
    }

    @Test
    fun closeAtZeroAsksForConfirmationThenCloses() {
        val store = addAccount("Savings")
        runBlocking {
            repo.addAccountTransfer(AccountTransfer(day, 1000, "", from = Store.BANK, to = store))
            repo.addAccountTransfer(AccountTransfer(day, 1000, "", from = store, to = Store.BANK))
        }
        showPage()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(strf(R.string.acc_close_named, "Savings")), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(strf(R.string.acc_close_named, "Savings")).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText(strf(R.string.acc_close_title, "Savings")).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.acc_close_message)).assertIsDisplayed()
        dialogButton(str(R.string.acc_close)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { accounts().any { it.store == store && it.closed } }
    }

    @Test
    fun closeWithABalanceOnlyExplainsAndKeepsTheAccountOpen() {
        val store = addAccount("Savings")
        runBlocking { repo.addAccountTransfer(AccountTransfer(day, 1000, "", from = Store.BANK, to = store)) }
        showPage()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(strf(R.string.acc_close_named, "Savings")), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(strf(R.string.acc_close_named, "Savings")).performClick()
        composeRule.onNodeWithText(strf(R.string.acc_not_empty_title, "Savings")).assertIsDisplayed()
        composeRule.onNodeWithText(strf(R.string.acc_not_empty_message, formatCents(1000L))).assertIsDisplayed()
        dialogButton(str(R.string.inv_ok)).performClick()
        composeRule.onAllNodesWithText(strf(R.string.acc_not_empty_title, "Savings")).assertCountEquals(0)
        assertTrue(accounts().any { it.store == store && !it.closed })
    }

    @Test
    fun reopenHasNoDialogAndOpensTheAccount() {
        val store = addAccount("Savings")
        runBlocking { repo.closeAccount(store) }
        showPage()
        composeRule.onNodeWithText(str(R.string.acc_closed)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strf(R.string.acc_reopen_named, "Savings")).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { accounts().any { it.store == store && !it.closed } }
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
    }

    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    @Test
    fun addDialogAddsAnAccountToTheList() {
        showPage()
        composeRule.onNodeWithText(str(R.string.acc_add)).performClick()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Savings 2")
        dialogButton(str(R.string.edit_save)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { accounts().any { it.name == "Savings 2" } }
        // The save writes the account and then its currencies, so the dialog closes after the name is stored.
        composeRule.waitUntil(timeoutMillis = 10_000) { composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
        composeRule.onNodeWithText("Savings 2").assertIsDisplayed()
    }

    @Config(qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    @Test
    fun renameDialogChangesTheNameOfAnAccount() {
        val store = addAccount("Savings")
        showPage()
        composeRule.waitUntilAtLeastOneExists(hasText("Savings") and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText("Savings") and hasClickAction()).performClick()
        composeRule.onNodeWithText(str(R.string.acc_rename_title)).assertIsDisplayed()
        assertEquals("Savings", fieldText(0))
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("Savings 2")
        dialogButton(str(R.string.edit_save)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { accounts().any { it.store == store && it.name == "Savings 2" } }
        composeRule.onNodeWithText("Savings 2").assertIsDisplayed()
    }

    @Test
    fun bankAndCashHaveNoActions() {
        showPage()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.store_bank)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.store_cash)).assertIsDisplayed()
        // A tap opens the currency dialog, which has no name field for them.
        composeRule.onNode(hasText(str(R.string.store_bank)) and hasClickAction()).performClick()
        composeRule.onNodeWithText(str(R.string.cur_currencies)).assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog())).assertCountEquals(0)
        dialogButton(str(R.string.edit_cancel)).performClick()
        composeRule.onAllNodesWithText(str(R.string.acc_close)).assertCountEquals(0)
        composeRule.onAllNodesWithText(str(R.string.acc_reopen)).assertCountEquals(0)
        composeRule.onAllNodesWithText(str(R.string.edit_delete)).assertCountEquals(0)
    }

    @Test
    fun settingsRowOpensTheAccountsPageAndBackReturnsToSettings() {
        composeRule.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.settings_group_data)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.acc_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.acc_help)), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.settings_group_data)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.categories)).assertIsDisplayed()
        composeRule.onAllNodesWithText(str(R.string.acc_help)).assertCountEquals(0)
    }

    // Forms: the account chips.

    private fun showExpenseForm(id: Long?): () -> Boolean {
        var done = false
        runBlocking { repo.ensureDefaultCategories() }
        composeRule.setContent {
            AppTheme { TransactionEditScreen(repo, id, TxKind.EXPENSE, onDone = { done = true }) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.category_other)), timeoutMillis = 10_000)
        return { done }
    }

    private fun otherExpenseCategoryId(): Long = runBlocking {
        repo.ensureDefaultCategories()
        db.categoryDao().getAll().first { it.kind == CategoryKind.EXPENSE && it.key == OTHER_CATEGORY_KEY }.id
    }

    @Test
    fun userAccountCanBeChosenInTheExpenseFormAndIsSaved() {
        val savings = addAccount("Savings")
        val done = showExpenseForm(null)
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("12")
        composeRule.onNodeWithText("Savings").performClick()
        composeRule.onNodeWithText(str(R.string.edit_save)).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        val rows = runBlocking { db.expenseDao().getAll() }
        assertEquals(1, rows.size)
        assertEquals(savings, rows.single().store)
        assertEquals(1200L, rows.single().amountCents)
    }

    @Test
    fun closedAccountIsNotOfferedForANewExpense() {
        val prepaid = addAccount("Prepaid")
        runBlocking { repo.closeAccount(prepaid) }
        showExpenseForm(null)
        composeRule.onNodeWithText(str(R.string.edit_seg_bank)).assertIsDisplayed()
        composeRule.onAllNodesWithText("Prepaid").assertCountEquals(0)
    }

    @Test
    fun closedAccountOfAnExpenseIsOfferedAndKeptWhenEditing() {
        val prepaid = addAccount("Prepaid")
        val categoryId = otherExpenseCategoryId()
        val id = runBlocking {
            repo.addAccountTransfer(AccountTransfer(day, 500, "", from = Store.BANK, to = prepaid))
            repo.addExpense(
                ExpenseEntity(
                    date = day, amountCents = 500, description = "Synthetic", categoryId = categoryId, store = prepaid,
                    method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                ),
            )
        }
        runBlocking { repo.closeAccount(prepaid) }
        val done = showExpenseForm(id)
        composeRule.waitUntilAtLeastOneExists(hasText("Prepaid"), timeoutMillis = 10_000)
        // Another chip is tapped: the closed account stays offered, and tapping it again keeps it.
        composeRule.onNodeWithText(str(R.string.edit_seg_bank)).performClick()
        composeRule.onNodeWithText("Prepaid").assertIsDisplayed()
        composeRule.onNodeWithText("Prepaid").performClick()
        composeRule.onNodeWithText(str(R.string.edit_save)).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { done() }

        assertEquals(prepaid, runBlocking { repo.getExpense(id) }!!.store)
    }

    @Test
    fun closedAccountOfAStockTradeIsOfferedWhenEditing() {
        val prepaid = addAccount("Prepaid")
        val buy = runBlocking {
            val buyId = repo.addTrade(day, "AAA", TradeSide.BUY, 1.0, 1000, "", prepaid)
            repo.addTrade(day.plusDays(1), "AAA", TradeSide.SELL, 1.0, 1000, "", prepaid)
            repo.closeAccount(prepaid)
            buyId
        }
        composeRule.setContent { AppTheme { TradeEditScreen(repo, buy, onDone = {}) } }
        composeRule.waitUntilAtLeastOneExists(hasText("Prepaid"), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.store_cash)).performClick()
        composeRule.onNodeWithText("Prepaid").assertIsDisplayed()
    }

    @Test
    fun openingBalancesShowOpenAccountsAndLeaveAClosedOneUntouched() {
        val savings = addAccount("Savings")
        val prepaid = addAccount("Prepaid")
        runBlocking {
            repo.closeAccount(prepaid)
            repo.setOpeningBalance(savings, 1000, day)
            repo.setOpeningBalance(prepaid, 500, day)
        }
        composeRule.setContent { AppTheme { OpeningBalancesScreen(repo, onBack = {}) } }
        composeRule.waitUntilAtLeastOneExists(hasText("Savings"), timeoutMillis = 10_000)
        composeRule.onAllNodesWithText("Prepaid").assertCountEquals(0)

        // Text fields in order: bank, cash, then the open accounts.
        composeRule.waitUntil(timeoutMillis = 10_000) { fieldText(2) == "10.00" }
        composeRule.onAllNodes(hasSetTextAction())[2].performTextReplacement("20")
        composeRule.onNodeWithText(str(R.string.edit_save)).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            runBlocking { repo.observeManualOpenings().first() }[savings]?.get("EUR")?.first == 2000L
        }
        assertEquals(500L, runBlocking { repo.observeManualOpenings().first() }[prepaid]?.get("EUR")?.first)
    }

    @Test
    fun closeDialogSaysMoneySetAsideHereIsTakenOutOfItsPots() {
        val store = addAccount("Savings")
        runBlocking {
            repo.addAccountTransfer(AccountTransfer(day, 50_000, "", from = Store.BANK, to = store))
            val pot = repo.addPot("Emergency")
            repo.addPotMove(PotMoveEntity(potId = pot, date = day, cents = 30_000, store = store, currency = "EUR"))
            // The balance goes to zero; the 300.00 of the pot stays set aside here.
            repo.addAccountTransfer(AccountTransfer(day, 50_000, "", from = store, to = Store.BANK))
        }
        showPage()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(strf(R.string.acc_close_named, "Savings")), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(strf(R.string.acc_close_named, "Savings")).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText(str(R.string.acc_close_message)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.pots_close_account_note)).assertIsDisplayed()
    }

    @Test
    fun closeDialogHasNoPotNoteWithoutMoneySetAside() {
        val store = addAccount("Savings")
        runBlocking {
            repo.addAccountTransfer(AccountTransfer(day, 1000, "", from = Store.BANK, to = store))
            repo.addAccountTransfer(AccountTransfer(day, 1000, "", from = store, to = Store.BANK))
        }
        showPage()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(strf(R.string.acc_close_named, "Savings")), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(strf(R.string.acc_close_named, "Savings")).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText(str(R.string.acc_close_message)).assertIsDisplayed()
        composeRule.onAllNodesWithText(str(R.string.pots_close_account_note)).assertCountEquals(0)
    }
}

/** The name rules of the Accounts dialogs, as plain functions (no Robolectric). Synthetic names only. */
class AccountNameRulesTest {

    private val savings = Store("ACCOUNT_1")
    private val shown = mapOf(
        Store.BANK to listOf("Bank account", "Bank"),
        Store.CASH to listOf("Cash", "Cash"),
        savings to listOf("Savings", "Savings"),
    )

    @Test
    fun newNameIsAccepted() {
        assertNull(accountNameProblem("Holiday", null, shown))
    }

    @Test
    fun renameKeepsItsOwnNameInAnotherCase() {
        assertNull(accountNameProblem("SAVINGS", savings, shown))
    }

    @Test
    fun nameOfCashIsADuplicate() {
        assertEquals(AccountNameProblem.DUPLICATE, accountNameProblem("Cash", null, shown))
    }

    @Test
    fun shortNameOfBankIsADuplicateIgnoringCase() {
        assertEquals(AccountNameProblem.DUPLICATE, accountNameProblem("bank", null, shown))
    }

    @Test
    fun fullNameOfBankIsADuplicate() {
        assertEquals(AccountNameProblem.DUPLICATE, accountNameProblem("Bank account", null, shown))
    }

    @Test
    fun nameOfAnotherAccountIsADuplicate() {
        assertEquals(AccountNameProblem.DUPLICATE, accountNameProblem("Savings", Store("ACCOUNT_2"), shown))
    }

    @Test
    fun blankNameIsBlank() {
        assertEquals(AccountNameProblem.BLANK, accountNameProblem("   ", null, shown))
    }

    @Test
    fun nameStopsAtThirtyCharacters() {
        assertEquals("A".repeat(30), clampAccountName("A".repeat(30) + "B"))
        assertEquals("A".repeat(30), clampAccountName("A".repeat(30)))
    }
}
