package app.accounting.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.test.assertCountEquals
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotMoveEntity
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Pots through the whole app (AppShell): the account page's chart, the pot page, the move form and an expense opened
 * from the pot, with the Back chain back to Home; the Pots tab with a pot deleted; a double tap on the tab; and an
 * account page without the chart when pots are off. Robolectric, synthetic data only: Bank 1 000.00, pot Emergency 300.00.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@ExperimentalTestApi
class PotsNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>().waitsForDatabase()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: AccountingRepository
    private val today = LocalDate.now()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = AccountingRepository(db)
        Tutorial.autoStartEnabled = false
        UpdateChecker.autoCheckEnabled = false
    }

    // The composition is disposed first, so its Flow collectors do not query the closed database.
    @After
    fun tearDown() {
        Tutorial.autoStartEnabled = false
        PotsSetting.set(context, false)
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = context.getString(id)

    /** Bank 1 000.00 from income, and the pot Emergency holding 300.00 of it. Returns the pot's id. */
    private fun seed(): Long = runBlocking {
        repo.ensureDefaultCategories()
        val incomeId = db.categoryDao().findByKey(OTHER_INCOME_CATEGORY_KEY)!!.id
        repo.addExpense(
            ExpenseEntity(
                date = today, amountCents = 100_000, description = "Savings deposit", categoryId = incomeId,
                store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = TxKind.INCOME,
            ),
        )
        val pot = repo.addPot("Emergency")
        repo.addPotMove(PotMoveEntity(potId = pot, date = today, cents = 30_000, store = Store.BANK, currency = "EUR"))
        pot
    }

    /** An expense of 80.00 paid from the pot: its row shows in the pot's activity. */
    private fun seedExpenseFromPot(pot: Long) = runBlocking {
        val categoryId = db.categoryDao().findByKey("GROCERIES")!!.id
        repo.addExpense(
            ExpenseEntity(
                date = today, amountCents = 8_000, description = "Repair", categoryId = categoryId,
                store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
                kind = TxKind.EXPENSE, potId = pot, potCents = 8_000,
            ),
        )
    }

    private fun launch(potsOn: Boolean) {
        PotsSetting.set(context, potsOn)
        composeRule.activity.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitForIdle()
    }

    private fun awaitHome() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun tapText(text: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(text) and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText(text) and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    private fun tapInDialog(text: String) {
        composeRule.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    private fun openBankPage() = tapText(str(R.string.store_bank))

    private fun potsTab() = composeRule.onNode(hasText(str(R.string.pots_title)) and isSelectable())

    @Test
    fun bankChartPotMoveAndBackReturnsHome() {
        seed()
        launch(potsOn = true)
        awaitHome()
        openBankPage()
        // The chart is the top of the account page: its legend lists the pot.
        composeRule.waitUntilAtLeastOneExists(hasText("Emergency") and hasClickAction(), timeoutMillis = 10_000)
        tapText("Emergency")
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pot_add)), timeoutMillis = 10_000)
        tapText(str(R.string.pot_add))
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)
        back() // form -> pot
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pot_add)), timeoutMillis = 10_000)
        back() // pot -> account page
        composeRule.waitUntilAtLeastOneExists(hasText("Emergency") and hasClickAction(), timeoutMillis = 10_000)
        back() // account page -> Home
        awaitHome()
    }

    @Test
    fun expenseOpenedFromThePotReturnsHomeByBack() {
        val pot = seed()
        seedExpenseFromPot(pot)
        launch(potsOn = true)
        awaitHome()
        openBankPage()
        tapText("Emergency")
        composeRule.waitUntilAtLeastOneExists(hasText("Repair") and hasClickAction(), timeoutMillis = 10_000)
        tapText("Repair")
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)
        back() // expense -> pot
        composeRule.waitUntilAtLeastOneExists(hasText("Repair") and hasClickAction(), timeoutMillis = 10_000)
        back() // pot -> account page
        composeRule.waitUntilAtLeastOneExists(hasText("Emergency") and hasClickAction(), timeoutMillis = 10_000)
        back() // account page -> Home
        awaitHome()
    }

    // The edit dialog holds a text field: a 320 dp screen keeps it idle (see app/src/test/CLAUDE.md).
    @Config(sdk = [36], qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
    @Test
    fun deletingThePotFromThePotsTabEndsOnThePotsTab() {
        seed()
        launch(potsOn = true)
        awaitHome()
        potsTab().performClick()
        composeRule.waitForIdle()
        tapText("Emergency")
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pot_add)), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(str(R.string.pot_edit)).performClick()
        tapInDialog(str(R.string.pot_delete))
        tapInDialog(str(R.string.pot_delete))
        composeRule.waitUntilDoesNotExist(hasText(str(R.string.pot_add)), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pots_new)), timeoutMillis = 10_000)
        potsTab().assertIsSelected()
        composeRule.onAllNodesWithText("Emergency").assertCountEquals(0)
    }

    @Test
    fun doubleTapOnThePotsTabKeepsTheTab() {
        seed()
        launch(potsOn = true)
        awaitHome()
        potsTab().performClick()
        potsTab().performClick()
        composeRule.waitForIdle()
        potsTab().assertIsSelected()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.pots_new)), timeoutMillis = 10_000)
    }

    @Test
    fun accountPageWithPotsOffHasNoChart() {
        seed()
        launch(potsOn = false)
        awaitHome()
        openBankPage()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.movements_balance)), timeoutMillis = 10_000)
        composeRule.onAllNodesWithText("Emergency").assertCountEquals(0)
        composeRule.onAllNodesWithText(str(R.string.pot_free)).assertCountEquals(0)
    }
}
