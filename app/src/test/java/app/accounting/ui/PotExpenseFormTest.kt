package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotMoveEntity
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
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
 * "Paid from" in the expense form, on Robolectric. Synthetic data only: the pot is "Synthetic pot", the account
 * "Synthetic wallet", and the amounts are invented. Bank holds 1000.00 of income so that the pot can set money aside.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class PotExpenseFormTest {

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

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private val paidFrom get() = str(R.string.pot_paid_from)
    private val noPot get() = str(R.string.pot_none)
    private val save get() = str(R.string.edit_save)

    /** Bank holds 1000.00 (income), a pot holds [potCents] of Bank in EUR. Returns the pot id. */
    private fun seedPot(potCents: Long = 30000L): Long = runBlocking {
        repo.ensureDefaultCategories()
        val income = db.categoryDao().findByKey(OTHER_INCOME_CATEGORY_KEY)!!.id
        repo.addExpense(
            ExpenseEntity(
                date = today, amountCents = 100000L, description = "Synthetic pay", categoryId = income, store = Store.BANK,
                method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.INCOME,
            ),
        )
        val pot = repo.addPot("Synthetic pot")
        repo.addPotMove(PotMoveEntity(potId = pot, date = today, cents = potCents, store = Store.BANK, currency = "EUR"))
        pot
    }

    /** Shows the form for [id] (null: a new row), a copy of [copyOf], with pots on or off. */
    private fun showForm(id: Long? = null, copyOf: Long? = null, potsOn: Boolean = true) {
        done = false
        runBlocking { repo.ensureDefaultCategories() }
        composeRule.activity.setContent {
            AppTheme {
                TransactionEditScreen(
                    repo, id, TxKind.EXPENSE, onDone = { done = true }, copyOf = copyOf,
                    onDuplicate = { _, _ -> }, potsOn = potsOn,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private var done = false

    private fun typeAmount(text: String) {
        composeRule.onAllNodes(hasSetTextAction())[0].performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun tapSave() {
        composeRule.onNodeWithText(save).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun allExpenses(): List<ExpenseEntity> = runBlocking { db.expenseDao().getAll() }

    private fun potMoneyLeft(pot: Long): Long = runBlocking {
        repo.observePotParts().first().filter { it.potId == pot }.sumOf { it.cents }
    }

    @Test
    fun rowIsHiddenWithPotsOff() {
        seedPot()
        showForm(potsOn = false)
        composeRule.onNodeWithText(paidFrom).assertDoesNotExist()
    }

    @Test
    fun choosingAPotAndSavingLowersThePot() {
        val pot = seedPot()
        showForm()
        typeAmount("100")
        composeRule.waitUntilAtLeastOneExists(hasText(noPot), 10_000)
        composeRule.onNodeWithText(paidFrom).performClick()
        composeRule.onNode(isSelectable() and hasText("Synthetic pot", substring = true)).performClick()
        composeRule.waitForIdle()
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done }

        val saved = allExpenses().single { it.kind == TxKind.EXPENSE }
        assertEquals(pot, saved.potId)
        assertEquals(10000L, saved.potCents)
        assertEquals(20000L, potMoneyLeft(pot))
    }

    @Test
    fun amountAboveThePotShowsTheNoteWithBothFigures() {
        seedPot(potCents = 30000L)
        showForm()
        composeRule.onNodeWithText(paidFrom).performClick()
        composeRule.onNode(isSelectable() and hasText("Synthetic pot", substring = true)).performClick()
        composeRule.waitForIdle()
        typeAmount("500")
        val note = str(R.string.pot_covers_part, formatCents(30000L, currency = "EUR"), formatCents(20000L, currency = "EUR"))
        composeRule.onNodeWithText(note).assertExists()
    }

    @Test
    fun editingAStoredExpenseShowsItsPot() {
        val pot = seedPot()
        val expense = runBlocking {
            repo.addExpense(
                ExpenseEntity(
                    date = today, amountCents = 10000L, description = "Synthetic repair", categoryId = db.categoryDao().findByKey(OTHER_CATEGORY_KEY)!!.id,
                    store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                    potId = pot,
                ),
            )
        }
        showForm(id = expense)
        composeRule.waitUntilAtLeastOneExists(hasText("Synthetic pot", substring = true), 10_000)
        composeRule.onNodeWithText(paidFrom).assertExists()
    }

    @Test
    fun refundHidesTheRowAndSavesWithoutAPot() {
        val pot = seedPot()
        showForm()
        typeAmount("50")
        composeRule.waitUntilAtLeastOneExists(hasText(paidFrom), 10_000)
        composeRule.onNode(isSelectable() and hasText(str(R.string.edit_type_refund))).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paidFrom).assertDoesNotExist()
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done }

        val refund = allExpenses().single { it.kind == TxKind.EXPENSE }
        assertNull(refund.potId)
        assertNull(refund.potCents)
        assertEquals(30000L, potMoneyLeft(pot))
    }

    @Test
    fun accountWithoutPotMoneyHidesTheRow() {
        seedPot()
        runBlocking { repo.addAccount("Synthetic wallet") }
        showForm()
        composeRule.waitUntilAtLeastOneExists(hasText(paidFrom), 10_000)
        composeRule.onNode(isSelectable() and hasText("Synthetic wallet")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paidFrom).assertDoesNotExist()
        composeRule.onNode(isSelectable() and hasText(str(R.string.edit_seg_bank))).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paidFrom).assertExists()
    }

    @Test
    fun duplicateKeepsThePot() {
        val pot = seedPot()
        val original = runBlocking {
            repo.addExpense(
                ExpenseEntity(
                    date = today, amountCents = 10000L, description = "Synthetic repair", categoryId = db.categoryDao().findByKey(OTHER_CATEGORY_KEY)!!.id,
                    store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.EXPENSE,
                    potId = pot,
                ),
            )
        }
        showForm(copyOf = original)
        composeRule.waitUntilAtLeastOneExists(hasText("Synthetic pot", substring = true), 10_000)
        tapSave()
        composeRule.waitUntil(timeoutMillis = 10_000) { done }

        val copy = allExpenses().single { it.kind == TxKind.EXPENSE && it.id != original }
        assertEquals(pot, copy.potId)
        assertEquals(10000L, copy.potCents)
    }

    @Test
    fun refundAndBackKeepsThePotChoice() {
        seedPot()
        showForm()
        typeAmount("100")
        composeRule.waitUntilAtLeastOneExists(hasText(noPot), 10_000)
        composeRule.onNodeWithText(paidFrom).performClick()
        composeRule.onNode(isSelectable() and hasText("Synthetic pot", substring = true)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Synthetic pot").assertExists()

        composeRule.onNode(isSelectable() and hasText(str(R.string.edit_type_refund))).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paidFrom).assertDoesNotExist()

        composeRule.onNode(isSelectable() and hasText(str(R.string.edit_type_expense))).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paidFrom).assertExists()
        composeRule.onNodeWithText("Synthetic pot").assertExists()
    }

    @Test
    fun currencyWithoutPotMoneyHidesTheRowAndBackRestoresTheChoice() {
        seedPot()
        runBlocking { repo.setAccountCurrencies(Store.BANK, listOf("EUR", "USD")) }
        showForm()
        composeRule.onNodeWithText(paidFrom).performClick()
        composeRule.onNode(isSelectable() and hasText("Synthetic pot", substring = true)).performClick()
        composeRule.waitForIdle()

        composeRule.onNode(isSelectable() and hasText("USD")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paidFrom).assertDoesNotExist()

        composeRule.onNode(isSelectable() and hasText("EUR")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paidFrom).assertExists()
        composeRule.onNodeWithText("Synthetic pot").assertExists()
    }

    @Test
    fun pickerAnnouncesTheSelectedPotAndListsOnlyPotsWithMoneyHere() {
        seedPot()
        runBlocking { repo.addPot("Synthetic empty") }
        showForm()
        composeRule.onNodeWithText(paidFrom).performClick()
        composeRule.onNode(isSelectable() and hasText("Synthetic pot", substring = true)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(paidFrom).performClick()
        composeRule.onNode(isSelectable() and hasText("Synthetic pot", substring = true)).assertIsSelected()
        composeRule.onNode(isSelectable() and hasText(noPot)).assertIsNotSelected()
        composeRule.onNodeWithText("Synthetic empty", substring = true).assertDoesNotExist()
    }
}
