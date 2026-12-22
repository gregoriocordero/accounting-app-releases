package app.accounting.ui

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.displayName
import app.accounting.model.CategoryKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The budget dialog on a plain compose rule (as the price dialog is tested). Save and Remove write through the
 * repository and the dialog really closes, so the write must survive the close. Synthetic data only.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w600dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class BudgetEditorTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = AccountingRepository(db)

    @After
    fun closeDatabase() {
        db.close()
    }

    private fun str(id: Int): String = context.getString(id)

    /** The budget stored for [id] now (null: none). */
    private fun storedBudget(id: Long): Long? = runBlocking { db.categoryDao().getById(id)?.budgetCents }

    /** Waits until the dialog titled [title] is gone from the screen. */
    private fun awaitDialogGone(title: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(title)).fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun saveWritesTheTypedBudgetAndRemoveClearsIt() {
        runBlocking { repo.ensureDefaultCategories() }
        val groceries = runBlocking { db.categoryDao().findByKey("GROCERIES")!! }
        runBlocking { repo.setCategoryBudget(groceries.id, 10_000) }
        val name = groceries.displayName(context)
        composeRule.setContent {
            AppTheme { BudgetEditor(repo, groceries.copy(budgetCents = 10_000), rememberCoroutineScope(), onDismiss = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(context.getString(R.string.budgets_dialog_title, name)), timeoutMillis = 10_000)
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("25,00")
        composeRule.onNode(hasText(str(R.string.edit_save)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { storedBudget(groceries.id) == 2_500L }
    }

    @Test
    fun removeClearsTheBudget() {
        runBlocking { repo.ensureDefaultCategories() }
        val groceries = runBlocking { db.categoryDao().findByKey("GROCERIES")!! }
        runBlocking { repo.setCategoryBudget(groceries.id, 10_000) }
        composeRule.setContent {
            AppTheme { BudgetEditor(repo, groceries.copy(budgetCents = 10_000), rememberCoroutineScope(), onDismiss = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_remove)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.budgets_remove)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { storedBudget(groceries.id) == null }
    }

    /** Save on the entries screen: the dialog closes and the write, the row and the total all show the new budget. */
    @Test
    fun budgetRowSaveOnTheEntriesScreenKeepsTheWriteAfterTheDialogCloses() {
        runBlocking { repo.ensureDefaultCategories() }
        val groceries = runBlocking { db.categoryDao().findByKey("GROCERIES")!! }
        runBlocking { repo.setCategoryBudget(groceries.id, 10_000) }
        val name = groceries.displayName(context)
        composeRule.setContent {
            AppTheme {
                CategoryEntriesScreen(
                    repository = repo,
                    target = CategoryEntriesTarget(CategoryKind.EXPENSE, name, listOf(groceries.id)),
                    period = BreakdownPeriod(),
                    onBack = {},
                    onOpenEntry = {},
                    onOpenTrade = {},
                    budgetsOn = true,
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_monthly)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.budgets_monthly)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(context.getString(R.string.budgets_dialog_title, name)), timeoutMillis = 10_000)
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("25,00")
        composeRule.onNode(hasText(str(R.string.edit_save)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        awaitDialogGone(context.getString(R.string.budgets_dialog_title, name))

        composeRule.waitUntil(timeoutMillis = 10_000) { storedBudget(groceries.id) == 2_500L }
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(2_500)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.budgets_monthly)) and hasClickAction()).assertExists()
    }

    /** Remove on the entries screen: the dialog closes, the write clears the budget and the row shows "No budget". */
    @Test
    fun budgetRowRemoveOnTheEntriesScreenKeepsTheWriteAfterTheDialogCloses() {
        runBlocking { repo.ensureDefaultCategories() }
        val groceries = runBlocking { db.categoryDao().findByKey("GROCERIES")!! }
        runBlocking { repo.setCategoryBudget(groceries.id, 2_500) }
        val name = groceries.displayName(context)
        composeRule.setContent {
            AppTheme {
                CategoryEntriesScreen(
                    repository = repo,
                    target = CategoryEntriesTarget(CategoryKind.EXPENSE, name, listOf(groceries.id)),
                    period = BreakdownPeriod(),
                    onBack = {},
                    onOpenEntry = {},
                    onOpenTrade = {},
                    budgetsOn = true,
                )
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(2_500)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.budgets_monthly)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_remove)), timeoutMillis = 10_000)
        composeRule.onNode(hasText(str(R.string.budgets_remove)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        awaitDialogGone(context.getString(R.string.budgets_dialog_title, name))

        composeRule.waitUntil(timeoutMillis = 10_000) { storedBudget(groceries.id) == null }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_no_budget)), timeoutMillis = 10_000)
    }

    /** Save on the Monthly budgets page, with its real dismissal: the write survives the dialog closing. */
    @Test
    fun budgetsPageSaveKeepsTheWriteAfterTheDialogCloses() {
        runBlocking { repo.ensureDefaultCategories() }
        val groceries = runBlocking { db.categoryDao().findByKey("GROCERIES")!! }
        val name = groceries.displayName(context)
        composeRule.setContent {
            AppTheme { BudgetsScreen(repo, onBack = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(name) and hasClickAction(), timeoutMillis = 10_000)
        composeRule.onNode(hasText(name) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(context.getString(R.string.budgets_dialog_title, name)), timeoutMillis = 10_000)
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("40,00")
        composeRule.onNode(hasText(str(R.string.edit_save)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        awaitDialogGone(context.getString(R.string.budgets_dialog_title, name))

        composeRule.waitUntil(timeoutMillis = 10_000) { storedBudget(groceries.id) == 4_000L }
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(4_000)), timeoutMillis = 10_000)
    }
}
