package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountTransfer
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.PotMoveEntity
import app.accounting.model.AssetClass
import app.accounting.model.CategoryKind
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * A double tap on the forms that write through [WriteOnce], and on the delete dialogs: the click action runs twice in
 * one UI-thread turn. One write, one onDone, no crash; and a refused write can be tried again. Synthetic data only.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class FormDoubleTapTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)
    private val day = LocalDate.of(2026, 1, 10)
    private var done = 0

    @Before
    fun seed() = runBlocking { repo.ensureDefaultCategories() }

    @After
    fun closeDatabase() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = context.getString(id, *args)

    private fun show(screen: @Composable () -> Unit) {
        composeRule.activity.setContent { AppTheme { screen() } }
        composeRule.waitForIdle()
    }

    private fun type(vararg texts: String) {
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis = 10_000)
        texts.forEachIndexed { i, text -> composeRule.onAllNodes(hasSetTextAction())[i].performTextReplacement(text) }
        composeRule.waitForIdle()
    }

    private fun clickAction(matcher: SemanticsMatcher): () -> Boolean {
        composeRule.waitUntilAtLeastOneExists(matcher, timeoutMillis = 10_000)
        val action = composeRule.onNode(matcher).fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.action
        return requireNotNull(action) { "no click action" }
    }

    private fun doubleTap(matcher: SemanticsMatcher) {
        val action = clickAction(matcher)
        composeRule.runOnUiThread {
            action()
            action()
        }
        composeRule.waitForIdle()
    }

    private fun button(id: Int) = hasText(str(id)) and hasClickAction()

    private fun dialogButton(id: Int) = button(id) and hasAnyAncestor(isDialog())

    private fun rows() = runBlocking {
        db.expenseDao().observeAllRange(LocalDate.of(2000, 1, 1), LocalDate.of(2100, 1, 1)).first()
    }

    private fun trades() = runBlocking { db.tradeDao().observeAll().first() }

    private fun expenseForm(kind: TxKind) {
        show { TransactionEditScreen(repo, null, kind, onDone = { done++ }) }
        type("12")
        doubleTap(button(R.string.edit_save))
        assertEquals(1, rows().size)
        assertEquals(1, done)
    }

    @Test
    fun expenseIsSavedOnce() = expenseForm(TxKind.EXPENSE)

    @Test
    fun earningIsSavedOnce() = expenseForm(TxKind.INCOME)

    @Test
    fun transferIsSavedOnce() {
        show { AccountTransferEditScreen(repo, null, onDone = { done++ }) }
        type("30")
        doubleTap(button(R.string.edit_save))
        assertEquals(2, rows().size) // one transfer is two rows
        assertEquals(1, done)
    }

    @Test
    fun deletingATransferTwiceDoesNotCrash() {
        val id = runBlocking {
            repo.addAccountTransfer(AccountTransfer(day, 500L, "", Store.BANK, Store.CASH))
            rows().first().id
        }
        show { AccountTransferEditScreen(repo, id, onDone = { done++ }) }
        composeRule.waitUntilAtLeastOneExists(button(R.string.edit_delete), timeoutMillis = 10_000)
        composeRule.onNode(button(R.string.edit_delete)).performClick()
        doubleTap(dialogButton(R.string.edit_delete))
        assertEquals(0, rows().size)
        assertEquals(1, done)
    }

    @Test
    fun stockTradeIsSavedOnce() {
        show { TradeEditScreen(repo, null, onDone = { done++ }) }
        type("AAA", "2", "10")
        doubleTap(button(R.string.inv_save))
        assertEquals(1, trades().size)
        assertEquals(1, rows().size)
        assertEquals(1, done)
    }

    @Test
    fun cryptoTradeIsSavedOnce() {
        show { TradeEditScreen(repo, null, onDone = { done++ }, asset = AssetClass.CRYPTO) }
        type("Coinone", "1", "100")
        doubleTap(button(R.string.inv_save))
        assertEquals(1, trades().size)
        assertEquals(1, done)
    }

    @Test
    fun cryptoDepositIsSavedOnce() {
        show { CryptoTransferEditScreen(repo, null, onDone = { done++ }) }
        type("500")
        doubleTap(button(R.string.inv_save))
        assertEquals(1, rows().size)
        assertEquals(1, done)
    }

    @Test
    fun deletingACategoryTwiceDoesNotCrash() {
        val id = runBlocking { repo.addCategory("Aaa", CategoryKind.EXPENSE) }
        show { CategoriesScreen(repo, onBack = {}) }
        val bin = hasContentDescription(str(R.string.cat_delete_named, "Aaa"))
        composeRule.waitUntilAtLeastOneExists(bin, timeoutMillis = 10_000)
        composeRule.onNode(bin).performClick()
        doubleTap(dialogButton(R.string.edit_delete))
        assertEquals(null, runBlocking { db.categoryDao().getById(id) })
    }

    @Test
    fun deletingAnAccountTwiceDoesNotCrash() {
        runBlocking { repo.addAccount("Zed") }
        show { AccountsScreen(repo, onBack = {}) }
        val delete = hasContentDescription(str(R.string.cat_delete_named, "Zed"))
        composeRule.waitUntilAtLeastOneExists(delete, timeoutMillis = 10_000)
        composeRule.onNode(delete).performClick()
        doubleTap(dialogButton(R.string.edit_delete))
        assertEquals(false, runBlocking { repo.observeAccounts().first() }.any { it.name == "Zed" })
    }

    @Test
    fun aRefusedSaveCanBeTriedAgain() {
        fun opening(euros: Long) = runBlocking { repo.setOpeningBalance(Store.BANK, euros * 100, day.minusDays(1)) }
        opening(1000)
        val pot = runBlocking { repo.addPot("Trip") }
        show { PotMoveScreen(repo, pot, null, false, onDone = { done++ }) }
        type("120")
        fun moves(): List<PotMoveEntity> = runBlocking { repo.observePotMoves(pot).first() }
        // The money goes away before the page hears of it, so the repository refuses the tap.
        val save = clickAction(button(R.string.edit_save))
        opening(10)
        composeRule.runOnUiThread { save() }
        composeRule.waitForIdle()
        assertEquals(0, moves().size)
        assertEquals(0, done)
        opening(1000)
        composeRule.waitForIdle()
        composeRule.onNode(button(R.string.edit_save)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, moves().size)
        assertEquals(1, done)
    }
}
