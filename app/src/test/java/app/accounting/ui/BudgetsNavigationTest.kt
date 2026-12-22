package app.accounting.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import androidx.test.core.app.ApplicationProvider

/** The Summary's budget add row through the whole app: it opens the Monthly budgets page, and Back returns to Summary. Synthetic data only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class BudgetsNavigationTest {

    companion object {
        init {
            UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>().waitsForDatabase()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before
    fun clearLedgerBefore() = runBlocking(Dispatchers.IO) {
        AppDatabase.get(context).clearAllTables()
    }

    @After
    fun clearLedger() = runBlocking(Dispatchers.IO) {
        AppDatabase.get(context).clearAllTables()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    @Test
    fun summaryAddRowOpensMonthlyBudgetsAndBackReturnsToSummary() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        // Categories with no budget: the Summary shows the add row.
        runBlocking { AccountingRepository(AppDatabase.get(context)).ensureDefaultCategories() }

        composeRule.onNode(hasText(str(R.string.summary_title)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_add)), timeoutMillis = 10_000)
        // The Summary's add row is below the fold on the default small screen.
        composeRule.onNodeWithText(str(R.string.budgets_add)).performScrollTo().performClick()

        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_help)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()

        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.budgets_add)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(str(R.string.budgets_add)).performScrollTo().assertIsDisplayed()
    }
}
