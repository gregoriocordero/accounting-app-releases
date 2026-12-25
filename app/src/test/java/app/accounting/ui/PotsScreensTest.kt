package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotMoveEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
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
 * The Pots tab, one pot's page and the move form. Robolectric, synthetic data only: round amounts, pot names "Trip"
 * and "Emergency". Dialogs with a text field run on a 320 dp screen (see app/src/test/CLAUDE.md).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class PotsScreensTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)
    private val day = LocalDate.of(2026, 1, 10)

    @After
    fun closeDatabase() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = context.getString(id)

    /** A bank opening balance of [euros] (whole euros, main currency). */
    private fun openBank(euros: Long) = runBlocking { repo.setOpeningBalance(Store.BANK, euros * 100, day.minusDays(1)) }

    private fun openCash(euros: Long) = runBlocking { repo.setOpeningBalance(Store.CASH, euros * 100, day.minusDays(1)) }

    private fun pot(name: String): Long = runBlocking { repo.addPot(name) }

    private fun put(potId: Long, store: Store, euros: Long, currency: String = "EUR") = runBlocking {
        repo.addPotMove(PotMoveEntity(potId = potId, date = day, cents = euros * 100, store = store, currency = currency))
    }

    private fun expense(store: Store, euros: Long, potId: Long? = null, description: String = "Repair"): Long = runBlocking {
        repo.ensureDefaultCategories()
        val category = db.categoryDao().findByKey("GROCERIES")!!
        repo.addExpense(
            ExpenseEntity(
                date = day, amountCents = euros * 100, description = description, categoryId = category.id,
                store = store, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
                kind = TxKind.EXPENSE, potId = potId,
            ),
        )
    }

    @Test
    fun entriesOfOneDayAreNewestFirstAlsoAcrossIdNineAndTen() {
        openBank(1000)
        val trip = pot("Trip")
        runBlocking {
            repo.ensureDefaultCategories()
            val category = db.categoryDao().findByKey("GROCERIES")!!
            for (id in 9L..10L) {
                db.potMoveDao().insert(PotMoveEntity(id = id, potId = trip, date = day, cents = id * 1_000, store = Store.BANK, currency = "EUR"))
                repo.addExpense(
                    ExpenseEntity(
                        id = id, date = day, amountCents = 100, description = "Buy $id", categoryId = category.id,
                        store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
                        kind = TxKind.EXPENSE, potId = trip,
                    ),
                )
            }
        }
        showPot(trip)
        val rows = listOf("Buy 10", "Buy 9", formatSignedCents(10_000, "EUR"), formatSignedCents(9_000, "EUR"))
        rows.forEach { composeRule.waitUntilAtLeastOneExists(hasText(it), timeoutMillis = 10_000) }
        val tops = rows.map { composeRule.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(tops.sorted(), tops)
    }

    private fun money(cents: Long) = formatCents(cents)

    /** Waits for [text] to show, then taps it. */
    private fun tapText(text: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 10_000)
        composeRule.onNodeWithText(text).performClick()
    }

    private fun typeInDialog(text: String) {
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement(text)
    }

    private fun clickInDialog(text: String) {
        composeRule.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
    }

    private fun showPots(onOpen: (Long) -> Unit = {}) {
        composeRule.activity.setContent { AppTheme { PotsScreen(repo, onOpenPot = onOpen) } }
    }

    private fun showPot(id: Long, onBack: () -> Unit = {}, onOpenMove: (Long) -> Unit = {}) {
        composeRule.activity.setContent {
            AppTheme {
                PotScreen(repo, id, onBack = onBack, onAddMoney = {}, onTakeOut = {}, onOpenMove = onOpenMove, onOpenExpense = {})
            }
        }
    }

    private fun showMove(id: Long, moveId: Long?, takeOut: Boolean, onDone: () -> Unit = {}) {
        composeRule.activity.setContent { AppTheme { PotMoveScreen(repo, id, moveId, takeOut, onDone) } }
    }

    @Test
    fun newPotIsCreatedAndOpened() {
        openBank(1000)
        var opened: Long? = null
        showPots(onOpen = { opened = it })
        tapText(str(R.string.pots_new))
        typeInDialog("Trip")
        clickInDialog(str(R.string.edit_save))
        composeRule.waitUntil(timeoutMillis = 10_000) { opened != null }
        assertEquals(listOf("Trip"), runBlocking { db.potDao().getAll().map { it.name } })
        assertEquals(runBlocking { db.potDao().getAll().single().id }, opened)
    }

    @Test
    fun blankOrTakenNameIsRefusedInTheDialog() {
        pot("Trip")
        showPots()
        tapText(str(R.string.pots_new))
        typeInDialog("  trip ")
        clickInDialog(str(R.string.edit_save))
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pot_name_taken)), timeoutMillis = 10_000)
        assertEquals(1, runBlocking { db.potDao().getAll().size })
    }

    @Test
    fun totalAndWhereLineShowTheMoneyOfTwoAccounts() {
        openBank(1000)
        openCash(200)
        val trip = pot("Trip")
        put(trip, Store.BANK, 100)
        put(trip, Store.CASH, 50)
        showPots()
        val where = "${storeShort(Store.BANK)} ${money(10_000)} · ${storeShort(Store.CASH)} ${money(5_000)}"
        composeRule.waitUntilAtLeastOneExists(hasText(where), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText(money(15_000)), timeoutMillis = 10_000)
    }

    @Test
    fun addingMoreThanTheFreeMoneyIsRefusedAndSaveIsOff() {
        openBank(300)
        val trip = pot("Trip")
        showMove(trip, null, takeOut = false)
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("500")
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pot_error_free)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.edit_save)).assertIsNotEnabled()
    }

    @Test
    fun takingOutMoreThanHeldIsRefused() {
        openBank(1000)
        val trip = pot("Trip")
        put(trip, Store.BANK, 100)
        showMove(trip, null, takeOut = true)
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("150")
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pot_error_held)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.edit_save)).assertIsNotEnabled()
    }

    @Test
    fun editingAStoredMoveChangesItsAmount() {
        openBank(1000)
        val trip = pot("Trip")
        val moveId = runBlocking {
            repo.addPotMove(PotMoveEntity(potId = trip, date = day, cents = 10_000, store = Store.BANK, currency = "EUR"))
        }
        showMove(trip, moveId, takeOut = false)
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("120")
        composeRule.onNodeWithText(str(R.string.edit_save)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { runBlocking { repo.getPotMove(moveId)?.cents } == 12_000L }
    }

    @Test
    fun deletingAnAddWhoseMoneyLeftThePotIsRefused() {
        openBank(1000)
        val trip = pot("Trip")
        val moveId = runBlocking {
            repo.addPotMove(PotMoveEntity(potId = trip, date = day, cents = 10_000, store = Store.BANK, currency = "EUR"))
        }
        expense(Store.BANK, 80, potId = trip)
        showMove(trip, moveId, takeOut = false)
        tapText(str(R.string.edit_delete))
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pot_delete_refused)), timeoutMillis = 10_000)
        assertTrue(runBlocking { repo.getPotMove(moveId) } != null)
    }

    @Test
    fun deletingATakeOutNeedingFreeMoneyIsRefusedWithTheFreeMessage() {
        openBank(1000)
        val trip = pot("Trip")
        put(trip, Store.BANK, 500)
        val takeOut = runBlocking {
            repo.addPotMove(PotMoveEntity(potId = trip, date = day, cents = -30_000, store = Store.BANK, currency = "EUR"))
        }
        // After the expense the balance is 300. Putting 300 back would set aside 500, above that balance.
        expense(Store.BANK, 700)
        showMove(trip, takeOut, takeOut = true)
        tapText(str(R.string.edit_delete))
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pot_error_free)), timeoutMillis = 10_000)
        assertTrue(runBlocking { repo.getPotMove(takeOut) } != null)
    }

    @Test
    fun deletingAMoveWithNoProblemRemovesIt() {
        openBank(1000)
        val trip = pot("Trip")
        val moveId = runBlocking {
            repo.addPotMove(PotMoveEntity(potId = trip, date = day, cents = 10_000, store = Store.BANK, currency = "EUR"))
        }
        var done = false
        showMove(trip, moveId, takeOut = false, onDone = { done = true })
        tapText(str(R.string.edit_delete))
        clickInDialog(str(R.string.edit_delete))
        composeRule.waitUntil(timeoutMillis = 10_000) { done }
        assertNull(runBlocking { repo.getPotMove(moveId) })
    }

    @Test
    fun expenseEatingIntoThePotShowsTheNotCoveredLine() {
        openBank(1000)
        val trip = pot("Trip")
        put(trip, Store.BANK, 500)
        // Paid from the account, not the pot: the balance falls to 300 under the 500 set aside.
        expense(Store.BANK, 700)
        showPot(trip)
        val line = str(R.string.pot_uncovered).format(storeShort(Store.BANK), money(20_000))
        composeRule.waitUntilAtLeastOneExists(hasText(line), timeoutMillis = 10_000)
    }

    @Test
    fun expensePartlyPaidByThePotShowsPartOfTheAmount() {
        openBank(1000)
        val trip = pot("Trip")
        put(trip, Store.BANK, 500)
        expense(Store.BANK, 800, potId = trip)
        showPot(trip)
        val part = str(R.string.pot_part_of).format(money(50_000), money(80_000))
        composeRule.waitUntilAtLeastOneExists(hasText(part, substring = true), timeoutMillis = 10_000)
    }

    @Test
    fun aPotInASecondCurrencyShowsItsOwnAmount() {
        runBlocking { repo.setAccountCurrencies(Store.BANK, listOf("EUR", "USD")) }
        runBlocking { repo.setOpeningBalance(Store.BANK, 100_000, day.minusDays(1), currency = "USD", mainCents = 90_000) }
        val trip = pot("Trip")
        put(trip, Store.BANK, 200, currency = "USD")
        // A second slot (cash in euros) makes the page list each account and currency on its own row.
        openCash(100)
        put(trip, Store.CASH, 30)
        showPot(trip)
        composeRule.waitUntilAtLeastOneExists(hasText("USD", substring = true), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(20_000, currency = "USD")).assertExists()
    }

    @Test
    fun aWholeUnitCurrencyRefusesDecimalsAndKeepsWholeUnits() {
        // Yen has no decimals: the move form takes whole units only.
        runBlocking { repo.setAccountCurrencies(Store.BANK, listOf("JPY")) }
        runBlocking { repo.setOpeningBalance(Store.BANK, 100_000, day.minusDays(1), currency = "JPY", mainCents = 6_000) }
        val trip = pot("Trip")
        showMove(trip, null, takeOut = false)
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("1.5")
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_amount_no_decimals)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(str(R.string.edit_save)).assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("100")
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(str(R.string.edit_amount_no_decimals)).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText(str(R.string.edit_save)).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { runBlocking { db.potMoveDao().getAll().size } == 1 }
        val stored = runBlocking { db.potMoveDao().getAll().single() }
        assertEquals("JPY", stored.currency)
        assertEquals(10_000L, stored.cents)
    }

    @Test
    fun deletingAPotFromItsPageClosesThePage() {
        val trip = pot("Trip")
        var closed = false
        showPot(trip, onBack = { closed = true })
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(str(R.string.pot_edit)), timeoutMillis = 10_000)
        composeRule.onNode(hasContentDescription(str(R.string.pot_edit))).performClick()
        clickInDialog(str(R.string.pot_delete))
        composeRule.waitForIdle()
        clickInDialog(str(R.string.pot_delete))
        composeRule.waitUntil(timeoutMillis = 10_000) { closed }
        assertEquals(0, runBlocking { db.potDao().getAll().size })
    }

    @Test
    fun renamingAPotChangesItsName() {
        val trip = pot("Trip")
        showPot(trip)
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(str(R.string.pot_edit)), timeoutMillis = 10_000)
        composeRule.onNode(hasContentDescription(str(R.string.pot_edit))).performClick()
        typeInDialog("Holiday")
        clickInDialog(str(R.string.edit_save))
        composeRule.waitUntil(timeoutMillis = 10_000) { runBlocking { db.potDao().getAll().single().name } == "Holiday" }
    }

    @Config(qualifiers = "it-rIT-w320dp-h891dp-xxhdpi", fontScale = 1.3f)
    @Test
    fun renameDialogButtonsStayOnOneLineInItalianWithLargeText() {
        composeRule.activity.setContent {
            AppTheme { PotNameDialog(title = str(R.string.pot_edit), initial = "Trip", taken = emptyList(), onSave = {}, onDismiss = {}, onDelete = {}) }
        }
        val tops = listOf(R.string.edit_cancel, R.string.edit_save, R.string.pot_delete).map { id ->
            val node = composeRule.onNode(hasText(str(id)) and hasAnyAncestor(isDialog()), useUnmergedTree = true).fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            assertEquals(1.3f, layouts.single().layoutInput.density.fontScale, 0.001f)
            assertEquals("lines of \"${str(id)}\"", 1, layouts.single().lineCount)
            node.positionInRoot.y
        }
        assertEquals("Cancel and Save on one row", tops[0], tops[1], 0.5f)
    }

    private fun storeShort(store: Store): String = when (store) {
        Store.BANK -> str(R.string.edit_seg_bank)
        Store.CASH -> str(R.string.edit_seg_cash)
        else -> store.name
    }
}
