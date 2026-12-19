package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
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
 * Duplicate on the edit form, through the whole AppShell, on synthetic rows only.
 * The copied row is opened from the Activity tab, so Back and Save return there.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class DuplicateEntryTest {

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

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun categoryId(key: String): Long = runBlocking {
        repo.ensureDefaultCategories()
        db.categoryDao().findByKey(key)!!.id
    }

    private fun row(
        description: String,
        amountCents: Long,
        kind: TxKind,
        categoryId: Long?,
        store: Store = Store.BANK,
        method: PaymentMethod = PaymentMethod.DIRECT,
        source: Source = Source.MANUAL,
        sourceRef: String? = null,
        date: LocalDate = LocalDate.now().withDayOfMonth(1),
    ) = ExpenseEntity(
        date = date,
        amountCents = amountCents,
        description = description,
        categoryId = categoryId,
        store = store,
        method = method,
        source = source,
        sourceRef = sourceRef,
        kind = kind,
    )

    private fun seed(entry: ExpenseEntity): Long = runBlocking { repo.addExpense(entry) }

    private fun allRows(): List<ExpenseEntity> = runBlocking { db.expenseDao().getAll() }

    private fun show() {
        composeRule.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** Opens the Activity tab and the row with this description. */
    private fun openFromActivity(description: String) {
        composeRule.onNode(hasText(str(R.string.activity_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(description) and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText(description) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_delete)), timeoutMillis = 10_000)
    }

    /** Taps Duplicate and waits until the new form is filled: its add title, then the copied description in its text field. */
    private fun tapDuplicate(addTitle: String, description: String) {
        composeRule.onNode(hasText(str(R.string.edit_duplicate)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(addTitle), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction() and hasText(description), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** Taps Save and waits until the form is gone; the list the row was opened from is then shown. */
    private fun tapSave() {
        composeRule.onNode(hasText(str(R.string.edit_save)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntilDoesNotExist(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    @Test
    fun duplicateSavesANewManualRowAndLeavesTheOriginal() {
        val groceries = categoryId("GROCERIES")
        val original = row(
            description = "Synthetic market",
            amountCents = 4_250,
            kind = TxKind.EXPENSE,
            categoryId = groceries,
            method = PaymentMethod.CREDIT_CARD,
            source = Source.IMPORT,
            sourceRef = "synthetic-ref-1",
        )
        val originalId = seed(original)
        val stored = runBlocking { repo.getExpense(originalId)!! }
        show()
        openFromActivity("Synthetic market")

        tapDuplicate(str(R.string.edit_title_add), "Synthetic market")
        composeRule.onNodeWithText(str(R.string.edit_title_add)).assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.edit_title_edit))).assertCountEquals(0)
        tapSave()

        // Back on the list the row was opened from (Activity), not Home.
        composeRule.onNode(hasText(str(R.string.activity_title)) and !hasClickAction()).assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.home_total))).assertCountEquals(0)

        val rows = allRows().filter { it.description == "Synthetic market" }
        assertEquals(2, rows.size)
        val copy = rows.single { it.id != originalId }
        assertEquals(LocalDate.now(), copy.date)
        assertEquals(4_250L, copy.amountCents)
        assertEquals(TxKind.EXPENSE, copy.kind)
        assertEquals(groceries, copy.categoryId)
        assertEquals(Store.BANK, copy.store)
        assertEquals(PaymentMethod.CREDIT_CARD, copy.method)
        assertEquals(Source.MANUAL, copy.source)
        assertNull(copy.sourceRef)
        assertEquals(stored, runBlocking { repo.getExpense(originalId) })
    }

    @Test
    fun duplicateOfARefundStaysARefund() {
        val groceries = categoryId("GROCERIES")
        seed(row("Synthetic return", -1_000, TxKind.EXPENSE, groceries))
        show()
        openFromActivity("Synthetic return")

        tapDuplicate(str(R.string.edit_title_add), "Synthetic return")
        tapSave()

        val copies = allRows().filter { it.description == "Synthetic return" }
        assertEquals(2, copies.size)
        assertEquals(setOf(-1_000L), copies.map { it.amountCents }.toSet())
        assertEquals(setOf(TxKind.EXPENSE), copies.map { it.kind }.toSet())
    }

    @Test
    fun duplicateOfAnEarningIsAnEarning() {
        val otherIncome = categoryId(OTHER_INCOME_CATEGORY_KEY)
        val originalId = seed(row("Synthetic bonus", 9_000, TxKind.INCOME, otherIncome))
        show()
        openFromActivity("Synthetic bonus")

        tapDuplicate(str(R.string.edit_title_add_income), "Synthetic bonus")
        composeRule.onNodeWithText(str(R.string.edit_title_add_income)).assertIsDisplayed()
        tapSave()

        val copies = allRows().filter { it.description == "Synthetic bonus" }
        assertEquals(2, copies.size)
        val copy = copies.single { it.id != originalId }
        assertEquals(TxKind.INCOME, copy.kind)
        assertEquals(Source.MANUAL, copy.source)
        assertEquals(9_000L, copy.amountCents)
        assertEquals(otherIncome, copy.categoryId)
        assertEquals(LocalDate.now(), copy.date)
    }

    @Test
    fun transferWithoutTradeHasNoDuplicateButton() {
        seed(row("Synthetic move", 500, TxKind.TRANSFER, categoryId = null))
        show()
        openFromActivity("Synthetic move")

        composeRule.onAllNodes(hasText(str(R.string.edit_duplicate))).assertCountEquals(0)
    }

    @Test
    fun copyOfAClosedAccountStartsOnBank() {
        val groceries = categoryId("GROCERIES")
        val savings = runBlocking { repo.addAccount("Synthetic savings") }
        seed(row("Synthetic offset", 1_000, TxKind.INCOME, categoryId(OTHER_INCOME_CATEGORY_KEY), store = savings))
        seed(row("Synthetic savings buy", 1_000, TxKind.EXPENSE, groceries, store = savings))
        runBlocking { repo.closeAccount(savings) }
        show()
        openFromActivity("Synthetic savings buy")

        tapDuplicate(str(R.string.edit_title_add), "Synthetic savings buy")
        tapSave()

        val copies = allRows().filter { it.description == "Synthetic savings buy" }
        assertEquals(2, copies.size)
        val copy = copies.single { it.store == Store.BANK }
        assertEquals(1_000L, copy.amountCents)
        assertEquals(groceries, copy.categoryId)
        assertEquals(Source.MANUAL, copy.source)
        assertEquals(1, copies.count { it.store == savings })
    }

    @Test
    fun duplicateOfACashewRowIsAManualRowWithNoCashewNote() {
        val groceries = categoryId("GROCERIES")
        val originalId = seed(
            row(
                description = "Synthetic cashew",
                amountCents = 1_250,
                kind = TxKind.EXPENSE,
                categoryId = groceries,
                source = Source.CASHEW,
                sourceRef = "Cashew!2",
            ),
        )
        show()
        openFromActivity("Synthetic cashew")
        // The original is a Cashew row: its form shows the Cashew note.
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_cashew_note)), timeoutMillis = 10_000)

        tapDuplicate(str(R.string.edit_title_add), "Synthetic cashew")
        // The copy is a new entry, not a Cashew row: no import note of either kind.
        composeRule.onAllNodes(hasText(str(R.string.edit_cashew_note))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(str(R.string.edit_import_note))).assertCountEquals(0)
        tapSave()

        val copy = allRows().single { it.id != originalId }
        assertEquals(Source.MANUAL, copy.source)
        assertNull(copy.sourceRef)
        val original = runBlocking { repo.getExpense(originalId)!! }
        assertEquals(Source.CASHEW, original.source)
        assertEquals("Cashew!2", original.sourceRef)

        // The next Cashew import replaces the Cashew rows and keeps the copy.
        runBlocking { repo.replaceCashew(emptyList(), emptyMap()) }
        assertEquals(listOf(copy.id), allRows().map { it.id })
    }
}
