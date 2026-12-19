package app.accounting.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.data.ExpenseEntity
import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/**
 * Horizontal swipes in the app. Tabs: a swipe on the bottom bar. Periods: a swipe anywhere on the page of
 * Summary, Activity (not while search is open) and Trends (monthly only). Synthetic data only.
 */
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
    val composeRule = createAndroidComposeRule<MainActivity>().waitsForDatabase()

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

    /** Swipes on the bottom tab bar, along its middle. Finger left is the next tab. */
    private fun swipeBar(left: Boolean) {
        composeRule.onNodeWithTag("bottom-tabs").performTouchInput {
            val y = centerY
            val from = if (left) Offset(width - 16f, y) else Offset(16f, y)
            val to = if (left) Offset(16f, y) else Offset(width - 16f, y)
            swipe(from, to)
        }
        composeRule.waitForIdle()
    }

    /** Swipes across the middle of the tab content: a point of the page, not the bar and not a title. */
    private fun swipePage(left: Boolean) {
        composeRule.onNodeWithTag("tab-content").performTouchInput {
            val y = height * 0.5f
            val from = if (left) Offset(width - 16f, y) else Offset(16f, y)
            val to = if (left) Offset(16f, y) else Offset(width - 16f, y)
            swipe(from, to)
        }
        composeRule.waitForIdle()
    }

    private fun assertPresent(text: String) {
        assertTrue("$text is not shown", composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty())
    }

    private fun assertAbsent(text: String) {
        assertTrue("$text is shown", composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())
    }

    /**
     * Room loads a new page's rows on another thread, and with the clock paused they reach the screen only as frames run.
     * Advances in short steps, so the slide (280 ms) is still running when the check is made.
     */
    private fun showUntilLoaded(text: String) {
        repeat(8) {
            if (composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(15)
            composeRule.mainClock.advanceTimeBy(16)
        }
    }

    /** The screen title is fixed: one node with its text, not the tab label (a selectable node). */
    private fun assertOnlyTheTitle(id: Int) {
        val shown = composeRule.onAllNodes(hasText(str(id)) and !isSelectable()).fetchSemanticsNodes().size
        assertTrue("${str(id)} is shown $shown times", shown == 1)
    }

    /** A synthetic expense of [date] in the Other category, saved before the app starts. */
    private fun seed(date: LocalDate, description: String = "Synthetic", cents: Long = 1_000) = runBlocking {
        val repo = AccountingRepository(AppDatabase.get(context))
        repo.ensureDefaultCategories()
        val other = checkNotNull(AppDatabase.get(context).categoryDao().findByKey(OTHER_CATEGORY_KEY))
        repo.addExpense(
            ExpenseEntity(
                date = date,
                amountCents = cents,
                description = description,
                categoryId = other.id,
                store = Store.BANK,
                method = PaymentMethod.DIRECT,
                source = Source.MANUAL,
                sourceRef = null,
            ),
        )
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
    fun swipeOnTheBottomBarMovesAcrossTabsAndStopsAtTheEnds() {
        awaitHome()
        assertSelected(R.string.tab_home)
        swipeBar(left = false)
        assertSelected(R.string.tab_home)
        swipeBar(left = true)
        assertSelected(R.string.summary_title)
        swipeBar(left = true)
        assertSelected(R.string.trends_title)
        swipeBar(left = true)
        assertSelected(R.string.activity_title)
        swipeBar(left = true)
        assertSelected(R.string.inv_title)
        swipeBar(left = true)
        assertSelected(R.string.inv_title)
        swipeBar(left = false)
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
        swipeBar(left = true)
        assertSelected(R.string.summary_title)
        swipeBar(left = true)
        assertSelected(R.string.trends_title)
        swipeBar(left = true)
        assertSelected(R.string.activity_title)
        swipeBar(left = true)
        assertSelected(R.string.activity_title)
    }

    @Test
    fun swipeInTheMiddleOfHomeDoesNotChangeTab() {
        awaitHome()
        swipePage(left = true)
        assertSelected(R.string.tab_home)
        swipePage(left = false)
        assertSelected(R.string.tab_home)
    }

    @Test
    fun swipeInTheMiddleOfSummaryChangesMonthAndKeepsTab() {
        awaitHome()
        composeRule.onNode(hasText(str(R.string.summary_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        val now = YearMonth.now()
        val current = monthShortLabel(now)
        val previous = monthShortLabel(now.minusMonths(1))
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        swipePage(left = false)
        composeRule.waitUntilAtLeastOneExists(hasText(previous), timeoutMillis = 10_000)
        assertSelected(R.string.summary_title)
        swipePage(left = true)
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        assertSelected(R.string.summary_title)
    }

    @Test
    fun swipeInTheMiddleOfActivityChangesMonthAndKeepsTab() {
        awaitHome()
        composeRule.onNode(hasText(str(R.string.activity_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        val now = YearMonth.now()
        val current = monthShortLabel(now)
        val next = monthShortLabel(now.plusMonths(1))
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        swipePage(left = true)
        composeRule.waitUntilAtLeastOneExists(hasText(next), timeoutMillis = 10_000)
        assertSelected(R.string.activity_title)
        swipePage(left = false)
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        assertSelected(R.string.activity_title)
    }

    @Test
    fun swipeInTheMiddleOfActivityDoesNothingWhileSearchIsOpen() {
        awaitHome()
        composeRule.onNode(hasText(str(R.string.activity_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        val now = YearMonth.now()
        val current = monthShortLabel(now)
        val next = monthShortLabel(now.plusMonths(1))
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription(str(R.string.search_open)).performClick()
        composeRule.waitForIdle()
        swipePage(left = true)
        composeRule.onNodeWithContentDescription(str(R.string.search_close)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        assertAbsent(next)
        assertSelected(R.string.activity_title)
    }

    @Test
    fun tabSwipeShowsBothTabsWhileSlidingAndOnlyTheNewOneAfter() {
        awaitHome()
        composeRule.mainClock.autoAdvance = false
        swipeBar(left = true)
        composeRule.mainClock.advanceTimeBy(100)
        assertPresent(str(R.string.home_total))
        assertPresent(str(R.string.spent_label))
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(str(R.string.home_total)).assertCountEquals(0)
        assertPresent(str(R.string.spent_label))
        assertSelected(R.string.summary_title)
    }

    @Test
    fun monthSwipeOnSummaryKeepsTheTitleFixedAndUpdatesTheChart() {
        val now = YearMonth.now()
        seed(now.atDay(1), cents = 1_000)
        seed(now.minusMonths(1).atDay(1), cents = 7_000)
        awaitHome()
        composeRule.onNode(hasText(str(R.string.summary_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        val current = monthShortLabel(now)
        val previous = monthShortLabel(now.minusMonths(1))
        composeRule.waitUntilAtLeastOneExists(hasText(current), timeoutMillis = 10_000)
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(1_000)), timeoutMillis = 10_000)
        composeRule.mainClock.autoAdvance = false
        swipePage(left = false)
        composeRule.mainClock.advanceTimeBy(100)
        // The title row is fixed: the Summary title is on the page once (the tab label is not counted).
        composeRule.onAllNodes(hasText(str(R.string.summary_title)) and hasAnyAncestor(hasTestTag("tab-content")))
            .assertCountEquals(1)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitUntilAtLeastOneExists(hasText(formatCents(7_000)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
        // The legend and the donut show the new month only.
        assertPresent(previous)
        assertAbsent(current)
        assertAbsent(formatCents(1_000))
        composeRule.onNode(hasContentDescription("${str(R.string.spent_label)} ${formatCents(7_000)}", substring = true))
            .assertExists()
        assertSelected(R.string.summary_title)
    }

    @Test
    fun swipeInTheMiddleOfTrendsChangesYearOnlyInMonthlyView() {
        seed(LocalDate.now())
        seed(LocalDate.now().minusYears(1))
        awaitHome()
        composeRule.onNode(hasText(str(R.string.trends_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        val year = LocalDate.now().year.toString()
        val lastYear = LocalDate.now().minusYears(1).year.toString()
        composeRule.waitUntilAtLeastOneExists(hasText(year), timeoutMillis = 10_000)
        swipePage(left = false)
        composeRule.waitUntilAtLeastOneExists(hasText(lastYear), timeoutMillis = 10_000)
        assertSelected(R.string.trends_title)
        swipePage(left = true)
        composeRule.waitUntilAtLeastOneExists(hasText(year), timeoutMillis = 10_000)

        // The yearly view has no swipe: the year stays, and it is back in the monthly view afterwards.
        composeRule.onNode(hasText(str(R.string.tab_year)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        swipePage(left = false)
        composeRule.waitForIdle()
        composeRule.onNode(hasText(str(R.string.tab_month)) and isSelectable()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(year), timeoutMillis = 10_000)
        assertAbsent(lastYear)
        assertSelected(R.string.trends_title)
    }

    @Test
    fun activityMonthSwipeSlidesOnlyTheListThenOnlyTheNewOne() {
        val now = YearMonth.now()
        seed(LocalDate.now(), "Synthetic this month")
        seed(now.plusMonths(1).atDay(1), "Synthetic next month")
        awaitHome()
        composeRule.onNode(hasText(str(R.string.activity_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        val current = monthShortLabel(now)
        val next = monthShortLabel(now.plusMonths(1))
        composeRule.waitUntilAtLeastOneExists(hasText("Synthetic this month"), timeoutMillis = 10_000)
        composeRule.mainClock.autoAdvance = false
        swipePage(left = true)
        composeRule.mainClock.advanceTimeBy(100)
        showUntilLoaded("Synthetic next month")
        assertOnlyTheTitle(R.string.activity_title)
        assertPresent(current)
        assertPresent(next)
        assertPresent("Synthetic this month")
        assertPresent("Synthetic next month")
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertOnlyTheTitle(R.string.activity_title)
        assertAbsent(current)
        assertPresent(next)
        assertAbsent("Synthetic this month")
        assertPresent("Synthetic next month")
        assertSelected(R.string.activity_title)
    }

    @Test
    fun trendsYearSwipeSlidesOnlyTheYearThenOnlyTheNewOne() {
        seed(LocalDate.now())
        seed(LocalDate.now().minusYears(1))
        awaitHome()
        composeRule.onNode(hasText(str(R.string.trends_title)) and isSelectable()).performClick()
        composeRule.waitForIdle()
        val year = LocalDate.now().year.toString()
        val lastYear = LocalDate.now().minusYears(1).year.toString()
        composeRule.waitUntilAtLeastOneExists(hasText(year), timeoutMillis = 10_000)
        composeRule.mainClock.autoAdvance = false
        swipePage(left = false)
        composeRule.mainClock.advanceTimeBy(100)
        assertOnlyTheTitle(R.string.trends_title)
        assertPresent(year)
        assertPresent(lastYear)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertOnlyTheTitle(R.string.trends_title)
        assertAbsent(year)
        assertPresent(lastYear)
        assertSelected(R.string.trends_title)
    }
}
