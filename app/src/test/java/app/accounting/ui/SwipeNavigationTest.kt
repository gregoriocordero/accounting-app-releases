package app.accounting.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.data.AppDatabase
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.YearMonth

/** Horizontal swipes in the app: between tabs, and on the period row of Summary and Activity. Synthetic data only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class SwipeNavigationTest {

    companion object {
        init {
            UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before
    fun clearLedger() = clear()

    @After
    fun clearLedgerAfter() = clear()

    private fun clear() = runBlocking(Dispatchers.IO) {
        AppDatabase.get(context).clearAllTables()
    }

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun awaitHome() {
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    /** A bottom tab: its label is selectable. */
    private fun tab(id: Int) = composeRule.onNode(hasText(str(id)) and isSelectable())

    private fun assertSelected(id: Int) {
        tab(id).assertIsSelected()
        composeRule.waitForIdle()
    }

    /** Swipes across the lower part of the tab content, away from the title row, so a period row does not take it. */
    private fun swipeTabs(left: Boolean) {
        composeRule.onNodeWithTag("tab-content").performTouchInput {
            val y = height * 0.9f
            val from = if (left) Offset(width - 16f, y) else Offset(16f, y)
            val to = if (left) Offset(16f, y) else Offset(width - 16f, y)
            swipe(from, to)
        }
        composeRule.waitForIdle()
    }

    /** Swipes on the label of a period selector (the period row). Finger left is the next period. */
    private fun swipePeriodLabel(label: String, left: Boolean) {
        composeRule.onNodeWithText(label).performTouchInput {
            val y = centerY
            val from = if (left) Offset(width - 2f, y) else Offset(2f, y)
            val to = if (left) Offset(2f, y) else Offset(width - 2f, y)
            swipe(from, to)
        }
        composeRule.waitForIdle()
    }

    private fun openSettings() {
        composeRule.onNodeWithContentDescription(str(R.string.tab_settings)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(str(R.string.settings_investments_tab)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.onNodeWithContentDescription(str(R.string.edit_back)).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun swipeMovesAcrossTabsAndStopsAtTheEnds() {
        awaitHome()
        assertSelected(R.string.tab_home)
        swipeTabs(left = false)
        assertSelected(R.string.tab_home)
        swipeTabs(left = true)
        assertSelected(R.string.summary_title)
        swipeTabs(left = true)
        assertSelected(R.string.trends_title)
        swipeTabs(left = true)
        assertSelected(R.string.activity_title)
        swipeTabs(left = true)
        assertSelected(R.string.inv_title)
        swipeTabs(left = true)
        assertSelected(R.string.inv_title)
        swipeTabs(left = false)
        assertSelected(R.string.activity_title)
    }

    @Test
    fun hiddenInvestmentsTabIsSkipped() {
        awaitHome()
        openSettings()
        composeRule.onNode(hasText(str(R.string.settings_investments_tab)) and isToggleable())
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        back()
        awaitHome()
        swipeTabs(left = true)
        assertSelected(R.string.summary_title)
        swipeTabs(left = true)
        assertSelected(R.string.trends_title)
        swipeTabs(left = true)
        assertSelected(R.string.activity_title)
        swipeTabs(left = true)
        assertSelected(R.string.activity_title)
    }

    @Test
    fun swipeOnActivityMonthRowChangesMonthAndKeepsTab() {
        awaitHome()
        composeRule.onNode(hasText(str(R.string.activity_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        val now = YearMonth.now()
        val current = monthShortLabel(now)
        val next = monthShortLabel(now.plusMonths(1))
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        swipePeriodLabel(current, left = true)
        composeRule.waitUntilAtLeastOneExists(hasText(next), timeoutMillis = 10_000)
        assertSelected(R.string.activity_title)
        swipePeriodLabel(next, left = false)
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        assertSelected(R.string.activity_title)
    }

    @Test
    fun swipeOnSummaryPeriodRowChangesPeriodAndKeepsTab() {
        awaitHome()
        composeRule.onNode(hasText(str(R.string.summary_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        val now = YearMonth.now()
        val current = monthShortLabel(now)
        val previous = monthShortLabel(now.minusMonths(1))
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        swipePeriodLabel(current, left = false)
        composeRule.waitUntilAtLeastOneExists(hasText(previous), timeoutMillis = 10_000)
        assertSelected(R.string.summary_title)
        swipePeriodLabel(previous, left = true)
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        assertSelected(R.string.summary_title)
    }
}
