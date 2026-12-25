package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * The category filter of the Activity search, on a 320 dp screen (the picker dialog's field only goes idle there).
 * Synthetic rows only; the dates are fixed in this year and 10 June of last year, so no test depends on the day it runs.
 *
 * Rows (all EXPENSE unless said; amounts in cents): "Shop milk" Groceries this year 300; "Shop pills" Health this year 500;
 * "Shop bonus" Salary INCOME this year 2000; "Shop move" TRANSFER with no category this year -1000; "Shop milk old"
 * Groceries last year 400; "Pharmacy pills" Health this year 700 (no "shop" in its text).
 * Query "shop", All: 5 rows, total -200 (-300 -500 +2000 -1000 -400), this year 4 rows, last year 1 row.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class ActivityCategoryFilterTest {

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

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private val thisYear: Int get() = LocalDate.now().year
    private val lastYear: Int get() = thisYear - 1

    private val groceries get() = str(R.string.category_groceries)
    private val health get() = str(R.string.category_health)
    private val salary get() = str(R.string.category_salary)
    private val pets get() = str(R.string.category_pets)
    private val other get() = str(R.string.category_other)
    private val allWord get() = str(R.string.activity_filter_all)
    private val categoryWord get() = str(R.string.edit_category)

    private fun row(date: LocalDate, cents: Long, text: String, categoryId: Long?, kind: TxKind) = ExpenseEntity(
        date = date,
        amountCents = cents,
        description = text,
        categoryId = categoryId,
        store = Store.BANK,
        method = PaymentMethod.DIRECT,
        source = Source.MANUAL,
        sourceRef = null,
        kind = kind,
    )

    private fun seedRows(extraGroceries: Int = 0) = runBlocking {
        repo.ensureDefaultCategories()
        val groceriesId = db.categoryDao().findByKey("GROCERIES")!!.id
        val healthId = db.categoryDao().findByKey("HEALTH")!!.id
        val salaryId = db.categoryDao().findByKey("SALARY")!!.id
        repo.addExpense(row(LocalDate.of(thisYear, 3, 5), 300, "Shop milk", groceriesId, TxKind.EXPENSE))
        repo.addExpense(row(LocalDate.of(thisYear, 3, 6), 500, "Shop pills", healthId, TxKind.EXPENSE))
        repo.addExpense(row(LocalDate.of(thisYear, 3, 8), 2_000, "Shop bonus", salaryId, TxKind.INCOME))
        repo.addExpense(row(LocalDate.of(thisYear, 3, 7), -1_000, "Shop move", null, TxKind.TRANSFER))
        repo.addExpense(row(LocalDate.of(lastYear, 6, 10), 400, "Shop milk old", groceriesId, TxKind.EXPENSE))
        repo.addExpense(row(LocalDate.of(thisYear, 3, 9), 700, "Pharmacy pills", healthId, TxKind.EXPENSE))
        // Groceries batch on 4 March: the scroll test needs more rows than fit on the screen.
        repeat(extraGroceries) { repo.addExpense(row(LocalDate.of(thisYear, 3, 4), 100, "Shop batch $it", groceriesId, TxKind.EXPENSE)) }
    }

    private fun show() {
        composeRule.setContent { AppTheme { AppShell(repo) } }
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    /** Opens the Activity tab, opens the search and types [query]; waits until a result row of it shows. */
    private fun searchFor(query: String) {
        composeRule.onNode(hasText(str(R.string.activity_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(str(R.string.search_open)), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(str(R.string.search_open)).performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput(query)
        composeRule.waitUntilAtLeastOneExists(hasText(query, substring = true, ignoreCase = true) and hasClickAction(), timeoutMillis = 10_000)
    }

    /** The total label for [n] listed rows, e.g. "Total · 2 entries". */
    private fun totalLabel(n: Int): String = composeRule.activity.resources.getQuantityString(R.plurals.search_total, n, n)

    /** The label of one year row, e.g. "2025 · 1 entry". */
    private fun yearLabel(year: Int, n: Int): String =
        composeRule.activity.resources.getQuantityString(R.plurals.search_year_total, n, year, n)

    /** The Total row while it is a button (two or more years): its label and value are in the one clickable node. */
    private fun totalButton(n: Int, cents: Long) = hasText(totalLabel(n)) and hasText(signedTotalText(cents)) and hasClickAction()

    /** The Total row's value while the years are closed: a plain text node, not clickable. */
    private fun totalValue(cents: Long) = hasText(signedTotalText(cents)) and !hasClickAction()

    /** A year row's value: a plain text node, not clickable. */
    private fun yearValue(cents: Long) = hasText(signedTotalText(cents)) and !hasClickAction()

    /** The Category row. Its label is "Category"; the picker's title is in the dialog, so it is excluded. */
    private fun categoryRow() = hasText(categoryWord) and hasClickAction() and !hasAnyAncestor(isDialog())

    /** The Category row showing [value]. */
    private fun categoryRowWith(value: String) = categoryRow() and hasText(value)

    /** A filter chip (All, Spent, Earned, Transfers): not the Category row, whose value can read "All" too. */
    private fun chip(label: String) = hasText(label) and hasClickAction() and !hasText(categoryWord) and !hasAnyAncestor(isDialog())

    /** A result row, by its description. */
    private fun resultRow(text: String) = hasText(text) and hasClickAction() and !hasAnyAncestor(isDialog())

    /** Anything inside the category picker dialog. */
    private fun inPicker(text: String) = hasText(text) and hasAnyAncestor(isDialog())

    private fun searchField() = hasSetTextAction() and !hasAnyAncestor(isDialog())

    private fun openCategoryPicker() {
        composeRule.onNode(categoryRow()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction() and hasAnyAncestor(isDialog()), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** Taps an option of the open picker; the dialog closes and the search applies. */
    private fun pick(label: String) {
        composeRule.onNode(inPicker(label) and hasClickAction()).performClick()
        composeRule.waitUntilDoesNotExist(isDialog(), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun setQuery(query: String) {
        composeRule.onNode(searchField()).performTextReplacement(query)
        composeRule.waitForIdle()
    }

    private fun tap(matcher: SemanticsMatcher) {
        composeRule.onNode(matcher).performClick()
        composeRule.waitForIdle()
    }

    private fun openEntry(text: String) {
        composeRule.onNode(resultRow(text)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.edit_save)), timeoutMillis = 10_000)
        back()
        composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    @Test
    fun categoryRowShowsAllAndThePickerListsOnlyThePresentCategories() {
        seedRows()
        show()
        searchFor("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)

        composeRule.onNode(categoryRowWith(allWord)).assertIsDisplayed()
        openCategoryPicker()
        // All first and selected (no category chosen), then exactly the three present ones; no transfer line.
        composeRule.onNode(inPicker(allWord) and isSelectable()).assertIsSelected()
        composeRule.onNode(inPicker(groceries) and hasClickAction()).assertIsDisplayed()
        composeRule.onNode(inPicker(health) and hasClickAction()).assertIsDisplayed()
        composeRule.onNode(inPicker(salary) and hasClickAction()).assertIsDisplayed()
        composeRule.onAllNodes(isSelectable() and hasAnyAncestor(isDialog())).assertCountEquals(4)
        composeRule.onAllNodes(inPicker(pets)).assertCountEquals(0)
        composeRule.onAllNodes(inPicker(other)).assertCountEquals(0)
    }

    @Test
    fun aPickFiltersRowsTotalCountYearsAndTheArrow() {
        seedRows()
        show()
        searchFor("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)

        // Groceries: "Shop milk" -300 and "Shop milk old" -400 = -700, two entries in two years, so the arrow stays.
        openCategoryPicker()
        pick(groceries)
        composeRule.onNode(categoryRowWith(groceries)).assertIsDisplayed()
        composeRule.onNode(totalButton(2, -700)).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop milk")).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop milk old")).assertIsDisplayed()
        composeRule.onAllNodes(resultRow("Shop pills")).assertCountEquals(0)
        composeRule.onAllNodes(resultRow("Shop bonus")).assertCountEquals(0)
        composeRule.onAllNodes(resultRow("Shop move")).assertCountEquals(0)
        // Years: this year -3.00 and last year -4.00.
        tap(totalButton(2, -700))
        composeRule.onNodeWithText(yearLabel(thisYear, 1)).assertIsDisplayed()
        composeRule.onNodeWithText(yearLabel(lastYear, 1)).assertIsDisplayed()
        composeRule.onAllNodes(yearValue(-300)).assertCountEquals(1)
        composeRule.onAllNodes(yearValue(-400)).assertCountEquals(1)
        tap(totalButton(2, -700))

        // Health: only "Shop pills" in this year (-5.00). One year left: no arrow, no year rows.
        openCategoryPicker()
        pick(health)
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(1)), timeoutMillis = 10_000)
        composeRule.onNode(categoryRowWith(health)).assertIsDisplayed()
        composeRule.onAllNodes(totalValue(-500)).assertCountEquals(1)
        composeRule.onAllNodes(hasText(totalLabel(1)) and hasClickAction()).assertCountEquals(0)
        composeRule.onAllNodes(hasText(yearLabel(thisYear, 1))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(yearLabel(lastYear, 1))).assertCountEquals(0)
        composeRule.onNode(resultRow("Shop pills")).assertIsDisplayed()
        composeRule.onAllNodes(resultRow("Shop milk")).assertCountEquals(0)

        // Salary: only "Shop bonus", earned +20.00.
        openCategoryPicker()
        pick(salary)
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(1)), timeoutMillis = 10_000)
        composeRule.onAllNodes(totalValue(2_000)).assertCountEquals(1)
        composeRule.onNode(resultRow("Shop bonus")).assertIsDisplayed()
    }

    @Test
    fun allBringsEverythingBackAndCancelChangesNothing() {
        seedRows()
        show()
        searchFor("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)

        // Cancel from All: nothing chosen, nothing changes.
        openCategoryPicker()
        tap(hasText(str(R.string.edit_cancel)) and hasAnyAncestor(isDialog()))
        composeRule.waitUntilDoesNotExist(isDialog(), timeoutMillis = 10_000)
        composeRule.onNode(categoryRowWith(allWord)).assertIsDisplayed()
        composeRule.onNode(totalButton(5, -200)).assertIsDisplayed()

        // Health, then Cancel from Health: Health stays.
        openCategoryPicker()
        pick(health)
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(1)), timeoutMillis = 10_000)
        openCategoryPicker()
        composeRule.onNode(inPicker(health) and isSelectable()).assertIsSelected()
        tap(hasText(str(R.string.edit_cancel)) and hasAnyAncestor(isDialog()))
        composeRule.waitUntilDoesNotExist(isDialog(), timeoutMillis = 10_000)
        composeRule.onNode(categoryRowWith(health)).assertIsDisplayed()
        composeRule.onAllNodes(totalValue(-500)).assertCountEquals(1)

        // All brings every row and both years back.
        openCategoryPicker()
        pick(allWord)
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)
        composeRule.onNode(categoryRowWith(allWord)).assertIsDisplayed()
        composeRule.onNode(totalButton(5, -200)).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop bonus")).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop milk old")).assertIsDisplayed()
    }

    @Test
    fun rowsWithoutACategoryAppearOnlyUnderAll() {
        seedRows()
        show()
        searchFor("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)

        openCategoryPicker()
        pick(groceries)
        composeRule.onAllNodes(resultRow("Shop move")).assertCountEquals(0)

        openCategoryPicker()
        pick(allWord)
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)
        composeRule.onNode(resultRow("Shop move")).assertIsDisplayed()
    }

    @Test
    fun matchesOfOneCategoryOnlyShowNoCategoryRow() {
        seedRows()
        show()
        searchFor("milk")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)

        composeRule.onAllNodes(categoryRow()).assertCountEquals(0)
        composeRule.onNode(resultRow("Shop milk")).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop milk old")).assertIsDisplayed()
    }

    @Test
    fun theChoiceStaysAfterAnEntryAndAQueryThatStillHoldsTheCategory() {
        seedRows()
        show()
        searchFor("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)
        openCategoryPicker()
        pick(groceries)

        // Open "Shop milk" and come back: Groceries is still chosen.
        openEntry("Shop milk")
        composeRule.onNode(categoryRowWith(groceries)).assertIsDisplayed()
        composeRule.onAllNodes(resultRow("Shop pills")).assertCountEquals(0)
        composeRule.onNode(totalButton(2, -700)).assertIsDisplayed()

        // Spent holds Groceries and Health: the choice still applies, so only the two Groceries rows show.
        tap(chip(str(R.string.activity_filter_spent)))
        composeRule.onNode(categoryRowWith(groceries)).assertIsDisplayed()
        composeRule.onAllNodes(resultRow("Shop pills")).assertCountEquals(0)
        composeRule.onNode(totalButton(2, -700)).assertIsDisplayed()

        // "milk" holds only Groceries: the row is not shown (one category), the choice still applies to its rows.
        setQuery("milk")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)
        composeRule.onAllNodes(categoryRow()).assertCountEquals(0)
        composeRule.onNode(resultRow("Shop milk")).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop milk old")).assertIsDisplayed()
        composeRule.onNode(totalButton(2, -700)).assertIsDisplayed()
    }

    @Test
    fun aMissingCategoryShowsAllWithRowsNotEmptyAndAppliesAgainWhenBack() {
        seedRows()
        show()
        searchFor("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)
        openCategoryPicker()
        pick(salary)
        composeRule.onAllNodes(totalValue(2_000)).assertCountEquals(1)

        // Spent holds no Salary row: the row says All, the rows are not empty, the total covers all three rows.
        tap(chip(str(R.string.activity_filter_spent)))
        composeRule.onNode(categoryRowWith(allWord)).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop milk")).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop pills")).assertIsDisplayed()
        composeRule.onAllNodes(resultRow("Shop bonus")).assertCountEquals(0)
        composeRule.onNode(totalButton(3, -1_200)).assertIsDisplayed()

        // All again: Salary is back in the matches and applies again.
        tap(chip(allWord))
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(1)), timeoutMillis = 10_000)
        composeRule.onNode(categoryRowWith(salary)).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop bonus")).assertIsDisplayed()
        composeRule.onAllNodes(resultRow("Shop milk")).assertCountEquals(0)
        composeRule.onAllNodes(totalValue(2_000)).assertCountEquals(1)
    }

    @Test
    fun aQueryWithoutTheCategoryAppliesItAgainWhenItsRowsAreBack() {
        seedRows()
        show()
        searchFor("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)
        openCategoryPicker()
        pick(health)
        composeRule.onAllNodes(totalValue(-500)).assertCountEquals(1)

        // "milk" has no Health row: the row is gone and the results are the Groceries rows, not empty.
        setQuery("milk")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(2)), timeoutMillis = 10_000)
        composeRule.onAllNodes(categoryRow()).assertCountEquals(0)
        composeRule.onNode(resultRow("Shop milk")).assertIsDisplayed()

        // Back to "shop": Health applies again.
        setQuery("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(1)), timeoutMillis = 10_000)
        composeRule.onNode(categoryRowWith(health)).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop pills")).assertIsDisplayed()
        composeRule.onAllNodes(resultRow("Shop milk")).assertCountEquals(0)
    }

    @Test
    fun theXClearsTheCategory() {
        seedRows()
        show()
        searchFor("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)
        openCategoryPicker()
        pick(health)
        composeRule.onNode(categoryRowWith(health)).assertIsDisplayed()

        tap(hasContentDescription(str(R.string.search_close)))
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(str(R.string.search_open)), timeoutMillis = 10_000)
        tap(hasContentDescription(str(R.string.search_open)))
        composeRule.onNode(searchField()).performTextInput("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(5)), timeoutMillis = 10_000)
        composeRule.onNode(categoryRowWith(allWord)).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop milk")).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop bonus")).assertIsDisplayed()
    }

    @Test
    fun aPickAfterScrollingFarDownShowsTheFirstResult() {
        // 40 more Groceries rows: 45 matches in all, so the list scrolls far down before the pick.
        seedRows(extraGroceries = 40)
        show()
        searchFor("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(45)), timeoutMillis = 10_000)
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        composeRule.waitForIdle()

        // Groceries: "Shop milk" and "Shop milk old" and 40 batch rows = 42 entries, -47.00; the first result is "Shop milk".
        openCategoryPicker()
        pick(groceries)
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(42)), timeoutMillis = 10_000)
        composeRule.onNode(totalButton(42, -4_700)).assertIsDisplayed()
        composeRule.onNode(resultRow("Shop milk")).assertIsDisplayed()
    }

    @Test
    fun typingAndErasingInAScrolledPickerShowsAllAgain() {
        // Twelve expense categories in the matches: the picker's list (All and twelve) scrolls on 320 dp.
        val keys = listOf("HOME", "MORTGAGE", "CAR", "CAR_PURCHASE", "FUEL_TOLLS", "PUBLIC_TRANSPORT",
            "BICYCLE", "HEALTH", "SPORT", "CLOTHING", "PERSONAL_CARE", "ELECTRONICS")
        runBlocking {
            repo.ensureDefaultCategories()
            keys.forEachIndexed { i, key ->
                val id = db.categoryDao().findByKey(key)!!.id
                repo.addExpense(row(LocalDate.of(thisYear, 3, 5), 100L + i, "Shop item $i", id, TxKind.EXPENSE))
            }
        }
        show()
        searchFor("shop")
        composeRule.waitUntilAtLeastOneExists(hasText(totalLabel(12)), timeoutMillis = 10_000)
        openCategoryPicker()
        composeRule.onNode(hasScrollToIndexAction() and hasAnyAncestor(isDialog())).performScrollToIndex(12)
        composeRule.waitForIdle()
        // All is scrolled off the top now; one letter, then erase: the list goes back to its top, so All shows again.
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("a")
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("")
        composeRule.waitForIdle()
        composeRule.onNode(inPicker(allWord) and hasClickAction()).assertIsDisplayed()
    }
}
