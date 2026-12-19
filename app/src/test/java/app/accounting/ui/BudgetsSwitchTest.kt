package app.accounting.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.displayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The Budgets switch in Settings: off hides the Settings page row and the Summary section. Synthetic data only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class BudgetsSwitchTest {

    companion object {
        init {
            app.accounting.update.UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    /** Default categories, and a budget on Groceries. Runs once the activity is up, as the other UI tests do. */
    private fun seed() = runBlocking {
        val repo = AccountingRepository(AppDatabase.get(context))
        repo.ensureDefaultCategories()
        repo.setCategoryBudget(AppDatabase.get(context).categoryDao().findByKey("GROCERIES")!!.id, 30_000)
    }

    @Before
    fun clearLedgerBefore() = runBlocking(Dispatchers.IO) {
        AppDatabase.get(context).clearAllTables()
    }

    @After
    fun clearLedger() = runBlocking(Dispatchers.IO) {
        AppDatabase.get(context).clearAllTables()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun awaitHome() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun openSettings() {
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.settings_budgets)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    private fun budgetsSwitchRow() = composeRule.onNode(hasText(str(R.string.settings_budgets)) and isToggleable())

    @Test
    fun settingsShowsTheMonthlyBudgetsPageWhileOn() {
        awaitHome()
        seed()
        openSettings()
        budgetsSwitchRow().performScrollTo().assertIsOn()
        composeRule.onNodeWithText(str(R.string.budgets_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.budgets_title)).performClick()
        composeRule.waitForIdle()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_no_budget)), timeoutMillis = 10_000)
        // The page is a lazy list on a small screen: scroll the Groceries row into view.
        val groceries = runBlocking { AppDatabase.get(context).categoryDao().findByKey("GROCERIES")!!.displayName(context) }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(groceries))
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(30_000)), timeoutMillis = 10_000)
        composeRule.onNodeWithText(formatCents(30_000)).assertIsDisplayed()
        back()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.settings_budgets)), timeoutMillis = 10_000)
    }

    @Test
    fun switchOffHidesTheSettingsRowAndTheSummarySection() {
        awaitHome()
        seed()
        openSettings()
        budgetsSwitchRow().performScrollTo().performClick()
        composeRule.waitForIdle()
        budgetsSwitchRow().assertIsOff()
        assertFalse(BudgetsSetting.isOn(context))
        composeRule.onAllNodesWithText(str(R.string.budgets_title)).assertCountEquals(0)

        back()
        awaitHome()
        composeRule.onNode(hasText(str(R.string.summary_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.spending_empty)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(str(R.string.budgets_section)).assertCountEquals(0)
    }

    @Test
    fun switchOnAgainShowsTheSummarySection() {
        awaitHome()
        seed()
        openSettings()
        budgetsSwitchRow().performScrollTo().performClick()
        composeRule.waitForIdle()
        budgetsSwitchRow().performClick()
        composeRule.waitForIdle()
        budgetsSwitchRow().assertIsOn()
        assertTrue(BudgetsSetting.isOn(context))
        back()
        awaitHome()
        composeRule.onNode(hasText(str(R.string.summary_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_section)), timeoutMillis = 10_000)
        composeRule.onAllNodesWithText(str(R.string.budgets_section)).onFirst().performScrollTo().assertIsDisplayed()
    }
}
