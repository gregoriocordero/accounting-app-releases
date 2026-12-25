package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.TxKind
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The category picker of the expense form, with its search field, on a 320 dp screen. Synthetic data: the category
 * names are the default ones; no amounts are used.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w320dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class CategoryPickerSearchTest {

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

    @After
    fun tearDown() {
        composeRule.activity.setContent { }
        composeRule.waitForIdle()
        db.close()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private val groceries get() = str(R.string.category_groceries)
    private val health get() = str(R.string.category_health)
    private val other get() = str(R.string.category_other)
    private val searchField get() = composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))

    private fun show() {
        runBlocking { repo.ensureDefaultCategories() }
        composeRule.activity.setContent {
            AppTheme {
                TransactionEditScreen(repo, null, TxKind.EXPENSE, onDone = {}, copyOf = null, onDuplicate = { _, _ -> }, potsOn = false)
            }
        }
        composeRule.waitForIdle()
    }

    private fun openPicker() {
        composeRule.onNode(hasText(str(R.string.edit_category)) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun scrollDialogTo(text: String) {
        composeRule.onNode(hasScrollToNodeAction() and hasAnyAncestor(isDialog()))
            .performScrollToNode(hasText(text) and hasAnyAncestor(isDialog()))
        composeRule.waitForIdle()
    }

    private fun typeSearch(text: String) {
        searchField.performTextReplacement(text)
        composeRule.waitForIdle()
    }

    @Test
    fun aPieceOfANameFiltersTheList() {
        show()
        openPicker()
        typeSearch("pharm")
        composeRule.onNode(hasText(health) and hasClickAction() and hasAnyAncestor(isDialog())).assertIsDisplayed()
        composeRule.onAllNodes(hasText(groceries) and hasClickAction() and hasAnyAncestor(isDialog())).assertCountEquals(0)
        composeRule.onAllNodes(hasText(other) and hasClickAction() and hasAnyAncestor(isDialog())).assertCountEquals(0)
    }

    @Test
    fun wildcardsFilterTheList() {
        show()
        openPicker()
        typeSearch("Gro*hold")
        composeRule.onNode(hasText(groceries) and hasClickAction() and hasAnyAncestor(isDialog())).assertIsDisplayed()
        typeSearch("Gro?eries")
        composeRule.onNode(hasText(groceries) and hasClickAction() and hasAnyAncestor(isDialog())).assertIsDisplayed()
        typeSearch("Gro??eries")
        composeRule.onAllNodes(hasText(groceries) and hasClickAction() and hasAnyAncestor(isDialog())).assertCountEquals(0)
    }

    @Test
    fun noResultTextWhenNothingIsLeft() {
        show()
        openPicker()
        typeSearch("zzqx")
        composeRule.onNodeWithText(str(R.string.search_no_results)).assertIsDisplayed()
        composeRule.onAllNodes(hasText(other) and hasClickAction() and hasAnyAncestor(isDialog())).assertCountEquals(0)
    }

    @Test
    fun choosingAFilteredCategoryFillsTheRow() {
        show()
        openPicker()
        typeSearch("pharm")
        composeRule.onNode(hasText(health) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText(health)).assertCountEquals(1)
        composeRule.onNode(hasText(str(R.string.edit_category)) and hasClickAction()).assertIsDisplayed()
    }

    @Test
    fun reopeningShowsTheFullListWithAnEmptyFieldAndTheCheckOnTheChosenCategory() {
        show()
        openPicker()
        typeSearch("pharm")
        composeRule.onNode(hasText(health) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForIdle()

        openPicker()
        scrollDialogTo(groceries)
        composeRule.onNode(hasText(groceries) and hasClickAction() and hasAnyAncestor(isDialog())).assertIsDisplayed()
        scrollDialogTo(health)
        composeRule.onNode(hasText(health) and isSelectable() and hasAnyAncestor(isDialog())).assertIsSelected()
    }

    @Test
    fun theFormsPickerHasNoAllLine() {
        show()
        openPicker()
        scrollDialogTo(groceries)
        composeRule.onNode(hasText(groceries) and hasClickAction() and hasAnyAncestor(isDialog())).assertIsDisplayed()
        composeRule.onAllNodes(hasText(str(R.string.activity_filter_all)) and hasClickAction() and hasAnyAncestor(isDialog())).assertCountEquals(0)
    }
}
